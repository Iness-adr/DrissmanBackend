package com.yowyob.DrissmanBackend.domain.model;

import static com.yowyob.DrissmanBackend.domain.model.Fixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** EF-ELV-007 : solde et état global calculés à partir de l'échéancier. */
class SettlementTest {

    private static final LocalDate DUE = LocalDate.of(2026, 3, 2);

    private static DueInstallment installment(int rank, long amount, Instant paidAt) {
        return new DueInstallment(UUID.randomUUID(), rank, amount, DUE, paidAt);
    }

    @Test
    void sans_echeance_il_n_y_a_ni_solde_ni_etat() {
        Settlement draft = Settlement.of(List.of());
        assertThat(draft).isEqualTo(new Settlement(0, 0));
        assertThat(draft.balance()).isZero();
        assertThat(draft.status()).isEmpty();
        assertThat(draft.isSettled()).isFalse();
    }

    @Test
    void l_etat_suit_les_echeances_payees() {
        Settlement none = Settlement.of(List.of(installment(1, 70_000, null), installment(2, 50_000, null)));
        assertThat(none.balance()).isEqualTo(120_000);
        assertThat(none.status()).contains(Settlement.Status.INITIATED);

        Settlement partial = Settlement.of(List.of(installment(1, 70_000, NOW), installment(2, 50_000, null)));
        assertThat(partial).isEqualTo(new Settlement(120_000, 70_000));
        assertThat(partial.balance()).isEqualTo(50_000);
        assertThat(partial.status()).contains(Settlement.Status.PARTIALLY_SETTLED);
        assertThat(partial.isSettled()).isFalse();

        Settlement all = Settlement.of(List.of(installment(1, 70_000, NOW), installment(2, 50_000, NOW)));
        assertThat(all.balance()).isZero();
        assertThat(all.status()).contains(Settlement.Status.SETTLED);
        assertThat(all.isSettled()).isTrue();
    }

    @Test
    void une_echeance_payee_en_retard_solde_quand_meme() {
        Instant late = NOW.plusSeconds(30 * 86_400L);
        assertThat(Settlement.of(List.of(installment(1, 100_000, late))).isSettled()).isTrue();
    }

    @Test
    void des_montants_incoherents_sont_refuses() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Settlement(-1, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> new Settlement(100, -1));
        assertThatIllegalArgumentException().isThrownBy(() -> new Settlement(100, 101));
    }
}
