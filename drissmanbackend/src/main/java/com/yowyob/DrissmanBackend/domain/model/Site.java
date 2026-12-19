package com.yowyob.DrissmanBackend.domain.model;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * @param id         identifiant de l'agence dans le Kernel
 * @param kernelCode code de l'agence, exigé par le Kernel à chaque modification
 */
public record Site(UUID id, UUID organizationId, String kernelCode, String name, Address address, String phone,
        String email, List<OpeningHours> openingHours, Set<LicenceCode> licenceCategories, boolean active,
        int version) {
}
