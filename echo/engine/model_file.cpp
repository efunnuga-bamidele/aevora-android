#include "model_file.h"
#include "quantisation.h"

#include <algorithm>
#include <cerrno>
#include <fcntl.h>
#include <limits>
#include <new>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

namespace echo::engine {
namespace {

constexpr std::uint64_t tensor_alignment = 64;
constexpr std::uint64_t data_alignment = 65536;
constexpr std::uint64_t metadata_limit = 16 * 1024 * 1024;
constexpr std::uint64_t tensor_limit = 65536;

class Cursor {
public:
    explicit Cursor(std::string_view contents) : rest_(contents) {}

    bool take(std::uint64_t count, std::string_view& value) noexcept {
        if (count > rest_.size()) return false;
        value = rest_.substr(0, static_cast<std::size_t>(count));
        rest_.remove_prefix(static_cast<std::size_t>(count));
        return true;
    }

    bool number(unsigned bytes, std::uint64_t& value) noexcept {
        std::string_view raw;
        if (!take(bytes, raw)) return false;
        value = 0;
        for (unsigned i = 0; i < bytes; ++i)
            value |= static_cast<std::uint64_t>(static_cast<unsigned char>(raw[i])) << (8 * i);
        return true;
    }

    std::size_t remaining() const noexcept { return rest_.size(); }

private:
    std::string_view rest_;
};

bool tensor_length(const TensorEntry& entry, std::uint64_t& expected) noexcept {
    const auto columns = entry.shape.back();
    const auto groups = columns / group_size + (columns % group_size != 0);
    const auto limit = std::numeric_limits<std::uint64_t>::max();
    switch (entry.type) {
        case TensorType::f32:
            if (columns > limit / 4) return false;
            expected = columns * 4;
            break;
        case TensorType::q4:
            if (groups > limit / 20) return false;
            expected = groups * 20;
            break;
        case TensorType::q8:
            if (groups > limit / 36) return false;
            expected = groups * 36;
            break;
        default: return false;
    }
    for (auto dim = entry.shape.begin(); dim != entry.shape.end() - 1; ++dim) {
        if (expected > limit / *dim) return false;
        expected *= *dim;
    }
    return true;
}

bool read_entry(Cursor& cursor, TensorEntry& entry, std::uint64_t file_size) {
    std::uint64_t name_length, type, rank, reserved;
    if (!cursor.number(2, name_length) || name_length == 0 || name_length > 255
            || !cursor.number(1, type) || !cursor.number(1, rank) || rank == 0 || rank > 8
            || !cursor.number(4, reserved) || reserved != 0)
        return false;
    entry.type = static_cast<TensorType>(type);
    if (!cursor.number(8, entry.offset) || !cursor.number(8, entry.length)
            || entry.offset % tensor_alignment != 0 || entry.offset > file_size
            || entry.length > file_size - entry.offset)
        return false;
    entry.shape.resize(static_cast<std::size_t>(rank));
    for (auto& dim : entry.shape) if (!cursor.number(8, dim) || dim == 0) return false;
    if (!cursor.take(name_length, entry.name)) return false;
    for (unsigned char ch : entry.name) if (ch < 0x21 || ch > 0x7e) return false;
    std::uint64_t expected;
    return tensor_length(entry, expected) && expected == entry.length;
}

} // namespace

ModelFileStatus ModelFile::open(const char* path, std::uint64_t byte_budget,
                                std::unique_ptr<ModelFile>& result) noexcept {
    if (!path || !*path || byte_budget == 0) return ModelFileStatus::invalid;
    const int fd = ::open(path, O_RDONLY | O_CLOEXEC | O_NONBLOCK);
    if (fd < 0) return errno == ENOENT ? ModelFileStatus::not_found : ModelFileStatus::io_error;
    struct stat status {};
    if (fstat(fd, &status) != 0) {
        ::close(fd);
        return ModelFileStatus::io_error;
    }
    if (!S_ISREG(status.st_mode) || status.st_size < 16) {
        ::close(fd);
        return ModelFileStatus::corrupt;
    }
    const auto size = static_cast<std::uint64_t>(status.st_size);
    if (size > byte_budget || size > std::numeric_limits<std::size_t>::max()) {
        ::close(fd);
        return ModelFileStatus::over_budget;
    }
    const auto length = static_cast<std::size_t>(size);
    void* mapping = mmap(nullptr, length, PROT_READ, MAP_PRIVATE, fd, 0);
    const int mapping_error = errno;
    ::close(fd);
    if (mapping == MAP_FAILED)
        return mapping_error == ENOMEM ? ModelFileStatus::out_of_memory : ModelFileStatus::io_error;

    auto candidate = std::unique_ptr<ModelFile>(new (std::nothrow) ModelFile(static_cast<const char*>(mapping), length));
    if (!candidate) {
        munmap(mapping, length);
        return ModelFileStatus::out_of_memory;
    }
    try {
        if (!candidate->parse()) return ModelFileStatus::corrupt;
    } catch (const std::bad_alloc&) {
        return ModelFileStatus::out_of_memory;
    }
    result = std::move(candidate);
    return ModelFileStatus::ok;
}

ModelFile::~ModelFile() {
    munmap(const_cast<char*>(mapping_), length_);
}

bool ModelFile::parse() {
    Cursor cursor(std::string_view(mapping_, length_));
    std::string_view magic;
    std::uint64_t version, header_size, count;
    if (!cursor.take(4, magic) || magic != "ECHO" || !cursor.number(4, version) || version != 1
            || !cursor.number(8, header_size) || header_size > metadata_limit || !cursor.take(header_size, metadata_)
            || !cursor.number(4, count) || count == 0 || count > tensor_limit || count > cursor.remaining() / 33)
        return false;
    const auto first = metadata_.find_first_not_of(" \t\r\n");
    if (first == std::string_view::npos || metadata_[first] != '{'
            || metadata_[metadata_.find_last_not_of(" \t\r\n")] != '}')
        return false;

    entries_.reserve(static_cast<std::size_t>(count));
    for (std::uint64_t i = 0; i < count; ++i) {
        TensorEntry entry{};
        if (!read_entry(cursor, entry, length_)) return false;
        entries_.push_back(std::move(entry));
    }
    const auto table_end = static_cast<std::uint64_t>(length_ - cursor.remaining());
    if (table_end > std::numeric_limits<std::uint64_t>::max() - (data_alignment - 1)) return false;
    std::uint64_t end = (table_end + data_alignment - 1) & ~(data_alignment - 1);
    std::sort(entries_.begin(), entries_.end(), [](const auto& a, const auto& b) { return a.offset < b.offset; });
    for (const auto& entry : entries_) {
        if (entry.offset < end) return false;
        end = entry.offset + entry.length;
    }
    std::sort(entries_.begin(), entries_.end(), [](const auto& a, const auto& b) { return a.name < b.name; });
    for (std::size_t i = 1; i < entries_.size(); ++i)
        if (entries_[i - 1].name == entries_[i].name) return false;
    return true;
}

const TensorEntry* ModelFile::find(std::string_view name) const noexcept {
    const auto entry = std::lower_bound(entries_.begin(), entries_.end(), name,
        [](const auto& candidate, auto query) { return candidate.name < query; });
    return entry != entries_.end() && entry->name == name ? &*entry : nullptr;
}

std::string_view ModelFile::tensor_bytes(std::string_view name) const noexcept {
    const auto* entry = find(name);
    return entry ? std::string_view(mapping_ + entry->offset, entry->length) : std::string_view{};
}

} // namespace echo::engine
