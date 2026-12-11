#pragma once

#include <array>
#include <cstddef>
#include <cstdint>

namespace echo::engine {

inline constexpr std::size_t group_size = 32;

struct GroupQ4 {
    float scale;
    std::array<std::uint8_t, group_size / 2> codes;
};

struct GroupQ8 {
    float scale;
    std::array<std::int8_t, group_size> codes;
};

// Quantises one group symmetrically. Q4 uses values -7 to 7, stored as
// unsigned nibbles offset by 8. The low nibble represents the even index.
bool quantise_q4(const std::array<float, group_size>& values, GroupQ4& out) noexcept;
bool quantise_q8(const std::array<float, group_size>& values, GroupQ8& out) noexcept;

bool uses_arm_dot_product() noexcept;

float dot(const GroupQ4& weights, const GroupQ8& input) noexcept;
float dot(const GroupQ8& weights, const GroupQ8& input) noexcept;

// Packs activations once, padding the last group with zero. The caller supplies
// exactly ceil(columns / group_size) scratch groups. Scratch may be partial on failure.
bool pack_activations(const float* values, std::size_t columns,
                      GroupQ8* scratch, std::size_t scratch_count) noexcept;

// Each output row owns input_count contiguous groups of weights. The size of
// the weight array must equal rows * input_count. The arrays must not overlap.
bool project(const GroupQ4* weights, std::size_t weight_count,
             const GroupQ8* input, std::size_t input_count, float* output, std::size_t rows) noexcept;
bool project(const GroupQ8* weights, std::size_t weight_count,
             const GroupQ8* input, std::size_t input_count, float* output, std::size_t rows) noexcept;

} // namespace echo::engine
