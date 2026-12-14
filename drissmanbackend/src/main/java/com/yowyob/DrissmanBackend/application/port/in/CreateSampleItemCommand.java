package com.yowyob.DrissmanBackend.application.port.in;

import java.util.UUID;

public record CreateSampleItemCommand(UUID tenantId, String name) {
}

