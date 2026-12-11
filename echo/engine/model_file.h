#pragma once

#include <cstdint>
#include <memory>
#include <string_view>
#include <vector>

namespace echo::engine {

enum class ModelFileStatus { ok, not_found, invalid, corrupt, over_budget, io_error, out_of_memory };
enum class TensorType : std::uint8_t { f32 = 1, q4 = 2, q8 = 3 };

struct TensorEntry {
    std::string_view name;
    TensorType type;
    std::vector<std::uint64_t> shape;
    std::uint64_t offset;
    std::uint64_t length;
};

// Views refer to the read-only mapping and expire on destruction. The file
// must remain immutable for the life of the mapping.
class ModelFile final {
public:
    static ModelFileStatus open(const char* path, std::uint64_t byte_budget,
                                std::unique_ptr<ModelFile>& result) noexcept;
    ~ModelFile();
    ModelFile(const ModelFile&) = delete;
    ModelFile& operator=(const ModelFile&) = delete;

    std::string_view metadata() const noexcept { return metadata_; }
    const std::vector<TensorEntry>& tensors() const noexcept { return entries_; }
    const TensorEntry* find(std::string_view name) const noexcept;
    std::string_view tensor_bytes(std::string_view name) const noexcept;

private:
    ModelFile(const char* mapping, std::size_t length) noexcept : mapping_(mapping), length_(length) {}
    bool parse();

    const char* mapping_;
    std::size_t length_;
    std::string_view metadata_;
    std::vector<TensorEntry> entries_;
};

} // namespace echo::engine
