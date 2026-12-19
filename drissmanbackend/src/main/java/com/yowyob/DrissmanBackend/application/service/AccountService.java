package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.port.in.ManageAccountUseCase;
import com.yowyob.DrissmanBackend.application.port.out.ProfilePort;
import com.yowyob.DrissmanBackend.application.port.out.ProfilePort.Profile;
import com.yowyob.DrissmanBackend.application.port.out.ProfilePort.ProfileUpdate;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class AccountService implements ManageAccountUseCase {

    private final ProfilePort profiles;

    public AccountService(ProfilePort profiles) {
        this.profiles = profiles;
    }

    @Override
    public Mono<Context> context(AuthenticatedUser user) {
        return Mono.zip(profiles.load(user), profiles.memberships(user)).map(data -> new Context(user.userId(),
                Stream.of(data.getT1().firstName(), data.getT1().lastName()).filter(s -> s != null && !s.isBlank())
                        .collect(Collectors.joining(" ")),
                user.organizationId(), user.siteId(), user.permissions(), data.getT2()));
    }

    @Override
    public Mono<Profile> profile(AuthenticatedUser user) {
        return profiles.load(user);
    }

    @Override
    public Mono<Profile> update(AuthenticatedUser user, ProfileUpdate update) {
        if (update.firstName() == null && update.lastName() == null && update.phone() == null) {
            return Mono.error(new DomainException(DomainException.Kind.INVALID, "NOTHING_TO_UPDATE",
                    "Aucune modification demandée."));
        }
        return profiles.update(user, update);
    }
}
