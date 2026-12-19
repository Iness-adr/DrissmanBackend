package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.application.port.in.ManageAccountUseCase;
import com.yowyob.DrissmanBackend.application.port.in.ManageAccountUseCase.Context;
import com.yowyob.DrissmanBackend.application.port.out.ProfilePort.Profile;
import com.yowyob.DrissmanBackend.application.port.out.ProfilePort.ProfileUpdate;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1/me")
public class AccountController {

    private static final String NOT_BLANK = "(?s).*\\S.*";

    private final ManageAccountUseCase account;

    public AccountController(ManageAccountUseCase account) {
        this.account = account;
    }

    @GetMapping("/context")
    public Mono<Context> context(@CurrentUser AuthenticatedUser user) {
        return account.context(user);
    }

    @GetMapping("/profile")
    public Mono<Profile> profile(@CurrentUser AuthenticatedUser user) {
        return account.profile(user);
    }

    @PatchMapping("/profile")
    public Mono<Profile> update(@CurrentUser AuthenticatedUser user, @Valid @RequestBody ProfileInput body) {
        return account.update(user, new ProfileUpdate(body.firstName(), body.lastName(), body.phone()));
    }

    /** Champs facultatifs, mais jamais vides. */
    record ProfileInput(@Size(max = 100) @Pattern(regexp = NOT_BLANK) String firstName,
            @Size(max = 100) @Pattern(regexp = NOT_BLANK) String lastName,
            @Size(max = 30) @Pattern(regexp = NOT_BLANK) String phone) {
    }
}
