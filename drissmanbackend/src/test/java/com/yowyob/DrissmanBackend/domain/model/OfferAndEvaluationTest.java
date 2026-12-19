package com.yowyob.DrissmanBackend.domain.model;

import static com.yowyob.DrissmanBackend.domain.model.Fixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yowyob.DrissmanBackend.domain.model.OfferTerms.Installment;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class OfferAndEvaluationTest {

    private static final Instant END = NOW.plusSeconds(86400);

    private static OfferTerms terms(boolean examIncluded, Installment... installments) {
        return new OfferTerms("Permis B", LicenceCode.B, 100_000, 20_000, examIncluded, 600, 1200, List.of(), List.of(),
                "Aucune", List.of(), List.of(installments), NOW, END, 2);
    }

    private static void refused(String code, ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOfSatisfying(DomainException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void la_somme_des_tranches_est_egale_au_total_du() {
        assertThat(terms(false, new Installment(1, 100_000, 0)).totalPrice()).isEqualTo(100_000);
        assertThat(terms(true, new Installment(1, 70_000, 0), new Installment(2, 50_000, 30)).totalPrice())
                .isEqualTo(120_000);
        refused("INSTALLMENTS_TOTAL_MISMATCH", () -> terms(true, new Installment(1, 100_000, 0)));
        refused("INSTALLMENTS_TOTAL_MISMATCH", () -> terms(false, new Installment(1, 99_999, 0)));
        refused("INSTALLMENTS_INVALID", () -> terms(false, new Installment(2, 100_000, 0)));
        refused("INSTALLMENTS_INVALID", () -> terms(false, new Installment(1, 60_000, 30),
                new Installment(2, 40_000, 10)));
    }

    @Test
    void une_offre_publiee_ne_change_plus_et_expire_seule() {
        OfferTerms terms = terms(false, new Installment(1, 100_000, 0));
        Offer draft = Offer.draft(UUID.randomUUID(), UUID.randomUUID(), null, terms, NOW);
        refused("OFFER_NOT_AVAILABLE", () -> draft.requireAvailable(NOW));
        Offer published = draft.edit(terms).publish(NOW);
        published.requireAvailable(NOW);
        refused("OFFER_NOT_EDITABLE", () -> published.edit(terms));
        refused("OFFER_NOT_DRAFT", () -> published.publish(NOW));
        refused("OFFER_STILL_PUBLISHED", () -> published.requireReplaceable(NOW));

        assertThat(published.statusAt(END.minusMillis(1))).isEqualTo(Offer.Status.PUBLISHED);
        assertThat(published.statusAt(END)).isEqualTo(Offer.Status.EXPIRED);
        published.requireReplaceable(END);
        refused("OFFER_NOT_PUBLISHED", () -> published.withdraw(END));
        refused("OFFER_NOT_AVAILABLE", () -> published.withdraw(NOW).requireAvailable(NOW));
        refused("OFFER_VALIDITY_INVALID", () -> draft.publish(END));
    }

    @Test
    void une_inscription_suit_son_cycle_et_s_active_une_seule_fois() {
        Enrollment submitted = Fixtures.enrollment("DRAFT").submit("v1", NOW);
        Enrollment active = submitted.activate(NOW);
        assertThat(active.seatHeld()).isTrue();
        refused("INVALID_STATUS_TRANSITION", () -> active.activate(NOW));
        refused("INVALID_STATUS_TRANSITION", () -> submitted.submit("v1", NOW));
        assertThat(active.terminate().seatHeld()).isFalse();
        refused("INVALID_STATUS_TRANSITION", () -> active.terminate().terminate());
    }

    @Test
    void les_seuils_portent_sur_le_total_et_sur_chaque_axe() {
        assertThat(marks("2.5", "4", "5.5").thresholdsMet()).isTrue();
        assertThat(marks("2.5", "4", "5.49").thresholdsMet()).isFalse();
        assertThat(marks("2.4", "8", "7").thresholdsMet()).isFalse();
        assertThat(marks("5", "3.9", "7").thresholdsMet()).isFalse();
        assertThat(marks("5", "8", "3.4").thresholdsMet()).isFalse();
        assertThat(marks("5", "8", "7").total()).isEqualByComparingTo("20");
        refused("MARK_OUT_OF_RANGE", () -> marks("5.1", "0", "0"));
        refused("MARK_OUT_OF_RANGE", () -> marks("-1", "0", "0"));
    }

    private static Evaluation.Marks marks(String knowledge, String traffic, String parking) {
        return new Evaluation.Marks(new BigDecimal(knowledge), new BigDecimal(traffic), new BigDecimal(parking));
    }
}
