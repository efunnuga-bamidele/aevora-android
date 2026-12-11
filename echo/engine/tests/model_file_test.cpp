#include "model_file.h"

#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <limits>
#include <string>
#include <vector>

using namespace echo::engine;

namespace {

using Bytes = std::vector<char>;
constexpr std::uint64_t data = 65536;

void require(bool condition, const char* message) {
    if (condition) return;
    std::fprintf(stderr, "%s\n", message);
    std::exit(1);
}

void write_number(Bytes& bytes, std::size_t offset, std::uint64_t value, unsigned size) {
    for (unsigned i = 0; i < size; ++i) bytes.at(offset + i) = static_cast<char>(value >> (8 * i));
}

void append_number(Bytes& bytes, std::uint64_t value, unsigned size) {
    const auto offset = bytes.size();
    bytes.resize(offset + size);
    write_number(bytes, offset, value, size);
}

void entry(Bytes& bytes, std::string_view name, TensorType type, std::uint64_t offset,
           std::uint64_t length, const std::vector<std::uint64_t>& shape) {
    append_number(bytes, name.size(), 2);
    append_number(bytes, static_cast<std::uint8_t>(type), 1);
    append_number(bytes, shape.size(), 1);
    append_number(bytes, 0, 4);
    append_number(bytes, offset, 8);
    append_number(bytes, length, 8);
    for (auto dim : shape) append_number(bytes, dim, 8);
    bytes.insert(bytes.end(), name.begin(), name.end());
}

void write_file(const std::string& path, const Bytes& content) {
    std::ofstream file(path, std::ios::binary | std::ios::trunc);
    file.write(content.data(), static_cast<std::streamsize>(content.size()));
    file.close();
    require(static_cast<bool>(file), "Could not write fixture");
}

} // namespace

int main(int argc, char** argv) {
    require(argc == 2, "Pass a temporary fixture path");
    const std::string path = argv[1], rejected = path + ".bad";
    Bytes file{'E', 'C', 'H', 'O'};
    constexpr std::string_view header = "{\"architecture\":\"test\"}";
    append_number(file, 1, 4);
    append_number(file, header.size(), 8);
    file.insert(file.end(), header.begin(), header.end());
    append_number(file, 3, 4);
    const auto first_entry = file.size();
    entry(file, "q8", TensorType::q8, data + 128, 36, {32});
    const auto second_entry = file.size();
    entry(file, "q4", TensorType::q4, data, 80, {2, 33});
    const auto third_entry = file.size();
    entry(file, "bias", TensorType::f32, data + 192, 8, {2});
    file.resize(data + 200);
    file[data] = 17;
    file[data + 128] = 29;
    file[data + 192] = 13;
    write_file(path, file);

    std::unique_ptr<ModelFile> model;
    require(ModelFile::open(path.c_str(), file.size() - 1, model) == ModelFileStatus::over_budget && !model,
        "Enforce file memory budget before mapping");
    require(ModelFile::open(path.c_str(), file.size(), model) == ModelFileStatus::ok && model,
        "Map a valid container");
    require(model->metadata() == header && model->tensors().size() == 3, "Read metadata and index");
    require(model->find("q4") && model->find("q4")->shape == std::vector<std::uint64_t>{2, 33},
        "Look up a row-padded Q4 tensor");
    require(model->tensor_bytes("q4").size() == 80 && model->tensor_bytes("q4")[0] == 17
            && model->tensor_bytes("q8")[0] == 29 && model->tensor_bytes("bias")[0] == 13,
        "Read exact mapped tensor ranges");
    require(!model->find("missing") && model->tensor_bytes("missing").empty(), "Unknown tensor is absent");

    const auto before = model.get();
    auto reject = [&](Bytes bad, const char* reason) {
        write_file(rejected, bad);
        require(ModelFile::open(rejected.c_str(), file.size(), model) == ModelFileStatus::corrupt
                && model.get() == before, reason);
    };
    Bytes bad = file;
    bad[0] = 'X';
    reject(bad, "Reject wrong magic");
    bad = file;
    write_number(bad, 4, 2, 4);
    reject(bad, "Reject unknown version");
    bad = file;
    write_number(bad, 8, std::numeric_limits<std::uint64_t>::max(), 8);
    reject(bad, "Reject an overflowing header length");
    bad = file;
    write_number(bad, first_entry + 8, data + 64, 8);
    reject(bad, "Reject overlapping tensors");
    bad = file;
    write_number(bad, first_entry + 8, data + 129, 8);
    reject(bad, "Reject misaligned tensors");
    bad = file;
    write_number(bad, third_entry + 16, 64, 8);
    reject(bad, "Reject a tensor extending past the file");
    bad = file;
    write_number(bad, second_entry + 24, std::numeric_limits<std::uint64_t>::max(), 8);
    reject(bad, "Reject dimensions that overflow the tensor size");
    bad = file;
    bad[second_entry + 41] = '8';
    reject(bad, "Reject duplicate names");
    bad = file;
    bad.resize(data);
    reject(bad, "Reject truncated data");
    model.reset();
    std::remove(path.c_str());
    std::remove(rejected.c_str());
    std::puts("Mapped ECHO container checks passed");
}
