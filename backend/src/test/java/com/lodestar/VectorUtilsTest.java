package com.lodestar;

import com.lodestar.common.VectorUtils;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class VectorUtilsTest {

    @Test
    void roundTripsSqlVectors() {
        float[] v = {1.0f, 0.0f, -0.5f};
        assertThat(VectorUtils.parse(VectorUtils.toSql(v))).containsExactly(v);
    }

    @Test
    void normalizesToUnitLength() {
        float[] n = VectorUtils.normalize(new float[]{3f, 4f});
        assertThat(n[0]).isCloseTo(0.6f, within(0.0001f));
        assertThat(n[1]).isCloseTo(0.8f, within(0.0001f));
    }

    @Test
    void computesMeanAndSubtracts() {
        float[] mean = VectorUtils.mean(List.of(new float[]{1f, 2f}, new float[]{3f, 4f}));
        assertThat(mean).containsExactly(2f, 3f);
        assertThat(VectorUtils.subtract(new float[]{4f, 5f}, new float[]{1f, 2f}))
                .containsExactly(3f, 3f);
    }

    @Test
    void blendsAndNormalizes() {
        float[] blended = VectorUtils.blend(new float[]{1f, 0f}, 0.7, new float[]{0f, 1f}, 0.3);
        float length = (float) Math.sqrt(blended[0] * blended[0] + blended[1] * blended[1]);
        assertThat(length).isCloseTo(1f, within(0.0001f));
    }
}
