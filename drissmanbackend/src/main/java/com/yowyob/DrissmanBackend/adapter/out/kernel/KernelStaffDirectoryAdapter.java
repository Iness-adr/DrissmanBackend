package com.yowyob.DrissmanBackend.adapter.out.kernel;

import com.yowyob.DrissmanBackend.adapter.out.kernel.AbstractKernelClient.KernelResponse;
import com.yowyob.DrissmanBackend.application.port.out.StaffDirectoryPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
public class KernelStaffDirectoryAdapter implements StaffDirectoryPort {

  private static final ParameterizedTypeReference<KernelResponse<List<Employee>>> EMPLOYEES =
      new ParameterizedTypeReference<>() { };

  private final HrmKernelClient hrm;

  public KernelStaffDirectoryAdapter(HrmKernelClient hrm) {
    this.hrm = hrm;
  }

  @Override
  public Mono<List<StaffMember>> activeMembers(AuthenticatedUser user) {
    return hrm.get(user, "/api/employees?organizationId={org}", EMPLOYEES, user.organizationId())
        .map(all -> all.stream()
            // Un membre invité n'a pas encore de compte : il ne peut pas conduire de séance.
            .filter(e -> e.userId() != null && "ACTIVE".equalsIgnoreCase(e.status())
                && user.organizationId().equals(e.organizationId()))
            .map(e -> new StaffMember(e.id(), e.userId(), e.displayName(), e.agencyId(), e.roleName()))
            .toList());
  }

  record Employee(UUID id, UUID organizationId, UUID userId, String email, String firstName, String lastName,
      UUID agencyId, String roleName, String status) {
    String displayName() {
      String name = Stream.of(firstName, lastName).filter(s -> s != null && !s.isBlank())
          .collect(Collectors.joining(" "));
      return name.isEmpty() ? String.valueOf(email) : name;
    }
  }
}
