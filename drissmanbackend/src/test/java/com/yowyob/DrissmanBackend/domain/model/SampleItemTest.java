package com.yowyob.DrissmanBackend.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SampleItemTest {
    @Test
    void createShouldTrimName() {
        SampleItem item = SampleItem.create(UUID.randomUUID(), " Demo ");
        assertThat(item.name()).isEqualTo("Demo");
    }
}

