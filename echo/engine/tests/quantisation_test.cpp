#include "quantisation.h"

#include <array>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <limits>

using namespace echo::engine;

namespace {

void require(bool condition, const char* message) {
    if (condition) return;
    std::fprintf(stderr, "%s\n", message);
    std::exit(1);
}

template <typename Weight>
void check_projection(bool (*quantise)(const std::array<float, group_size>&, Weight&) noexcept) {
    std::array<float, group_size + 3> values{};
    values[0] = 8;
    values[31] = -8;
    values[32] = 4;
    values[34] = -4;
    std::array<GroupQ8, 2> input{};
    require(pack_activations(values.data(), values.size(), input.data(), input.size()), "Pack activation tail");
    require(input[1].codes[2] == -127 && input[1].codes[3] == 0 && input[1].codes.back() == 0,
        "Pad unused activation lanes");
    require(!pack_activations(values.data(), values.size(), input.data(), 1), "Reject short scratch");
    require(!pack_activations(nullptr, values.size(), input.data(), input.size()), "Reject missing activations");

    std::array<Weight, 4> weights{};
    std::array<float, group_size> row{};
    row[0] = 7;
    row[31] = -7;
    require(quantise(row, weights[0]), "First row first group");
    row.fill(7);
    require(quantise(row, weights[1]), "First row second group");
    row.fill(0);
    row[31] = 7;
    require(quantise(row, weights[2]), "Second row first group");
    row.fill(0);
    row[0] = -7;
    require(quantise(row, weights[3]), "Second row second group");
    std::array<float, 2> output{};
    require(!project(weights.data(), 3, input.data(), input.size(), output.data(), output.size()),
        "Reject mismatched matrix shape");
    require(output[0] == 0 && output[1] == 0, "Invalid shapes leave output untouched");
    require(project(weights.data(), weights.size(), input.data(), input.size(), output.data(), output.size()),
        "Project the two rows");
    require(std::abs(output[0] - 112) < 0.001f && std::abs(output[1] + 84) < 0.001f,
        "Projection preserves row order and sums both groups");
    values.back() = std::numeric_limits<float>::infinity();
    require(!pack_activations(values.data(), values.size(), input.data(), input.size()), "Reject invalid activation tail");
}
} // namespace

int main(int argc, char** argv) {
    if (argc == 2) require(uses_arm_dot_product() == (argv[1][0] == '1'), "Unexpected CPU kernel selection");
    check_projection<GroupQ4>(quantise_q4);
    check_projection<GroupQ8>(quantise_q8);
    GroupQ4 q4{};
    GroupQ8 q8{}, input{};
    std::array<float, group_size> values{}, activations{};
    require(quantise_q4(values, q4) && q4.scale == 0 && q4.codes.front() == 0x88, "Q4 zero group");
    require(quantise_q8(values, q8) && q8.scale == 0 && q8.codes.front() == 0, "Q8 zero group");

    for (std::size_t lane = 0; lane < group_size; ++lane) {
        values.fill(0);
        activations.fill(0);
        values[lane] = (lane % 2 == 0) ? -7 : 7;
        activations[lane] = -127;
        require(quantise_q4(values, q4) && quantise_q8(values, q8) && quantise_q8(activations, input),
            "Signed lane quantisation");
        require(dot(q4, input) == values[lane] * activations[lane], "Q4 lane order and sign");
        require(dot(q8, input) == values[lane] * activations[lane], "Q8 lane order and sign");
    }

    for (std::size_t i = 0; i < group_size; ++i) {
        values[i] = static_cast<float>(static_cast<int>(i % 15) - 7) / 4;
        activations[i] = static_cast<float>(static_cast<int>(i * 43 % 255) - 127) / 8;
    }
    const double exact = [&] {
        double sum = 0;
        for (std::size_t i = 0; i < group_size; ++i) sum += values[i] * activations[i];
        return sum;
    }();
    require(quantise_q4(values, q4) && quantise_q8(values, q8) && quantise_q8(activations, input),
        "Mixed group quantisation");
    require(dot(q4, input) == exact, "Packed weights with exact representable activations");
    require(std::abs(dot(q8, input) - exact) < 1, "Q8 mixed-group quantisation error");

    const auto previous = q4;
    values[0] = std::numeric_limits<float>::quiet_NaN();
    require(!quantise_q4(values, q4) && q4.scale == previous.scale && q4.codes == previous.codes,
        "Q4 rejects non-finite data without altering output");
    values[0] = std::numeric_limits<float>::infinity();
    const auto old_q8 = q8;
    require(!quantise_q8(values, q8) && q8.scale == old_q8.scale && q8.codes == old_q8.codes,
        "Q8 rejects non-finite data without altering output");
    values.fill(std::numeric_limits<float>::max());
    require(quantise_q8(values, q8) && q8.codes.front() == 127, "Largest finite Q8 input");
    require(quantise_q4(values, q4) && q4.codes.front() == 0xff, "Largest finite Q4 input");
    require(dot(q4, GroupQ8{}) == 0 && dot(q8, GroupQ8{}) == 0, "Zero input with large weights");

    std::puts(uses_arm_dot_product() ? "Q4/Q8 ARM dot-product checks passed" : "Q4/Q8 portable checks passed");
}
