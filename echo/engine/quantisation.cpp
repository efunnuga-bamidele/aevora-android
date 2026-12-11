#include "quantisation.h"

#include <algorithm>
#include <cmath>
#include <limits>

#if defined(__aarch64__) && defined(__linux__) && defined(__clang__) && !defined(ECHO_PORTABLE_CPU)
#define ECHO_ARM_DOT_PRODUCT
#include <arm_neon.h>
#include <asm/hwcap.h>
#include <sys/auxv.h>
#endif

namespace echo::engine {
namespace {

bool choose_scale(const std::array<float, group_size>& values, float limit, float& scale) noexcept {
    float maximum = 0;
    for (float value : values) {
        if (!std::isfinite(value)) return false;
        maximum = std::max(maximum, std::abs(value));
    }
    scale = maximum == 0 ? 0 : std::max(maximum / limit, std::numeric_limits<float>::denorm_min());
    return true;
}

std::int8_t code(float value, float scale, float limit) noexcept {
    if (scale == 0) return 0;
    return static_cast<std::int8_t>(std::clamp(std::round(value / scale), -limit, limit));
}

} // namespace

bool quantise_q4(const std::array<float, group_size>& values, GroupQ4& out) noexcept {
    GroupQ4 result{};
    if (!choose_scale(values, 7, result.scale)) return false;
    for (std::size_t i = 0; i < result.codes.size(); ++i) {
        const auto low = code(values[2 * i], result.scale, 7) + 8;
        const auto high = code(values[2 * i + 1], result.scale, 7) + 8;
        result.codes[i] = static_cast<std::uint8_t>(low | (high << 4));
    }
    out = result;
    return true;
}

bool quantise_q8(const std::array<float, group_size>& values, GroupQ8& out) noexcept {
    GroupQ8 result{};
    if (!choose_scale(values, 127, result.scale)) return false;
    for (std::size_t i = 0; i < result.codes.size(); ++i)
        result.codes[i] = code(values[i], result.scale, 127);
    out = result;
    return true;
}

namespace {

#ifdef ECHO_ARM_DOT_PRODUCT
__attribute__((target("dotprod")))
std::int32_t dot_arm(const GroupQ4& weights, const GroupQ8& input) noexcept {
    const auto packed = vld1q_u8(weights.codes.data());
    const auto offset = vdupq_n_u8(8);
    const auto low = vsubq_u8(vandq_u8(packed, vdupq_n_u8(15)), offset);
    const auto high = vsubq_u8(vshrq_n_u8(packed, 4), offset);
    auto acc = vdotq_s32(vdupq_n_s32(0), vreinterpretq_s8_u8(vzip1q_u8(low, high)), vld1q_s8(input.codes.data()));
    acc = vdotq_s32(acc, vreinterpretq_s8_u8(vzip2q_u8(low, high)), vld1q_s8(input.codes.data() + 16));
    return vaddvq_s32(acc);
}

__attribute__((target("dotprod")))
std::int32_t dot_arm(const GroupQ8& weights, const GroupQ8& input) noexcept {
    auto acc = vdotq_s32(vdupq_n_s32(0), vld1q_s8(weights.codes.data()), vld1q_s8(input.codes.data()));
    acc = vdotq_s32(acc, vld1q_s8(weights.codes.data() + 16), vld1q_s8(input.codes.data() + 16));
    return vaddvq_s32(acc);
}
#endif

double scaled_dot(std::int32_t sum, float weight_scale, float input_scale) noexcept {
    return static_cast<double>(sum) * weight_scale * input_scale;
}

} // namespace

bool uses_arm_dot_product() noexcept {
#ifdef ECHO_ARM_DOT_PRODUCT
    static const bool available = (getauxval(AT_HWCAP) & HWCAP_ASIMDDP) != 0;
    return available;
#else
    return false;
#endif
}

namespace {

double group_dot(const GroupQ4& weights, const GroupQ8& input) noexcept {
#ifdef ECHO_ARM_DOT_PRODUCT
    if (uses_arm_dot_product()) return scaled_dot(dot_arm(weights, input), weights.scale, input.scale);
#endif
    std::int32_t sum = 0;
    for (std::size_t i = 0; i < weights.codes.size(); ++i) {
        const int packed = weights.codes[i];
        sum += ((packed & 15) - 8) * input.codes[2 * i];
        sum += ((packed >> 4) - 8) * input.codes[2 * i + 1];
    }
    return scaled_dot(sum, weights.scale, input.scale);
}

double group_dot(const GroupQ8& weights, const GroupQ8& input) noexcept {
#ifdef ECHO_ARM_DOT_PRODUCT
    if (uses_arm_dot_product()) return scaled_dot(dot_arm(weights, input), weights.scale, input.scale);
#endif
    std::int32_t sum = 0;
    for (std::size_t i = 0; i < group_size; ++i) sum += weights.codes[i] * input.codes[i];
    return scaled_dot(sum, weights.scale, input.scale);
}

template <typename Weight>
bool project_rows(const Weight* weights, std::size_t weight_count, const GroupQ8* input,
                  std::size_t input_count, float* output, std::size_t rows) noexcept {
    if (!weights || !input || !output || input_count == 0 || rows == 0
            || weight_count % input_count != 0 || weight_count / input_count != rows)
        return false;
    for (std::size_t row = 0; row < rows; ++row) {
        double total = 0;
        for (std::size_t block = 0; block < input_count; ++block)
            total += group_dot(weights[block], input[block]);
        output[row] = static_cast<float>(total);
        weights += input_count;
    }
    return true;
}

} // namespace

float dot(const GroupQ4& weights, const GroupQ8& input) noexcept {
    return static_cast<float>(group_dot(weights, input));
}

float dot(const GroupQ8& weights, const GroupQ8& input) noexcept {
    return static_cast<float>(group_dot(weights, input));
}

bool pack_activations(const float* values, std::size_t columns,
                      GroupQ8* scratch, std::size_t scratch_count) noexcept {
    const auto needed = columns / group_size + (columns % group_size != 0);
    if (!values || !scratch || needed == 0 || needed != scratch_count) return false;
    for (std::size_t block = 0; block < needed; ++block) {
        std::array<float, group_size> group{};
        const auto count = std::min(columns, group_size);
        std::copy_n(values, count, group.begin());
        if (!quantise_q8(group, scratch[block])) return false;
        values += count;
        columns -= count;
    }
    return true;
}

bool project(const GroupQ4* weights, std::size_t weight_count,
             const GroupQ8* input, std::size_t input_count, float* output, std::size_t rows) noexcept {
    return project_rows(weights, weight_count, input, input_count, output, rows);
}

bool project(const GroupQ8* weights, std::size_t weight_count,
             const GroupQ8* input, std::size_t input_count, float* output, std::size_t rows) noexcept {
    return project_rows(weights, weight_count, input, input_count, output, rows);
}

} // namespace echo::engine
