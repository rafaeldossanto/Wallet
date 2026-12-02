package com.wallet.core.provider.pluggy;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MeuPluggyInstitutionsTest {

    private static final String ICONS = "https://cdn.pluggy.ai/assets/connector-icons/";

    @Test
    void theBankCodeOfTheFirstAccountNamesTheInstitution() {
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("260/0001/1234567-8"))))
                .contains(new MeuPluggyInstitutions.Institution("Nubank", ICONS + "212.svg"));
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("237/1234/12345-6"))))
                .contains(new MeuPluggyInstitutions.Institution("Bradesco", ICONS + "203.svg"));
    }

    @Test
    void leadingZerosDoNotMatter() {
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("001/1234/12345-6"))))
                .contains(new MeuPluggyInstitutions.Institution("Banco do Brasil", ICONS + "211.svg"));
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("1/1234/12345-6"))))
                .map(MeuPluggyInstitutions.Institution::name).contains("Banco do Brasil");
    }

    @Test
    void theFirstAccountWithAKnownCodeDecides() {
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("999/1/1"), bank("341/1/1"), bank("237/1/1"))))
                .map(MeuPluggyInstitutions.Institution::name).contains("Itaú");
    }

    @Test
    void xpWithoutAnythingCalledRicoStaysXp() {
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("348/1/1"), bank("102/1/1"), card("Cartão Visa"))))
                .contains(new MeuPluggyInstitutions.Institution("XP", ICONS + "202.svg"));
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("102/1/1"))))
                .map(MeuPluggyInstitutions.Institution::name).contains("XP");
    }

    @Test
    void xpCodesWithARicoCardAreRico() {
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("348/1/1"), bank("102/1/1"), card("Cartão Rico Visa"))))
                .contains(new MeuPluggyInstitutions.Institution("Rico Investimentos", ICONS + "205.svg"));
    }

    @Test
    void ricoIsFoundInTheMarketingNameAndIgnoresCase() {
        PluggyDtos.Account marketing = new PluggyDtos.Account("c", "i", "CREDIT", "CREDIT_CARD", null, "Cartão",
                "RICO Mastercard", null, "BRL", null, null);
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("348/1/1"), marketing)))
                .map(MeuPluggyInstitutions.Institution::name).contains("Rico Investimentos");
    }

    @Test
    void aNameThatOnlyContainsTheLettersIsNotRico() {
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("348/1/1"), card("Cartão Americo Visa"))))
                .map(MeuPluggyInstitutions.Institution::name).contains("XP");
    }

    @Test
    void ricoOnlyAppliesToTheXpCodes() {
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("237/1/1"), card("Cartão Rico"))))
                .map(MeuPluggyInstitutions.Institution::name).contains("Bradesco");
    }

    @Test
    void withoutABankAccountThereIsNothingToResolve() {
        assertThat(MeuPluggyInstitutions.resolve(List.of(card("Cartão Rico Visa")))).isEmpty();
        assertThat(MeuPluggyInstitutions.resolve(List.of())).isEmpty();
    }

    @Test
    void anUnknownCodeResolvesNothing() {
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank("999/1/1")))).isEmpty();
    }

    @Test
    void accountsWithoutAUsableTransferNumberAreIgnored() {
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank(null), bank("237"), bank("abc/1/1"), bank("/1/1"),
                new PluggyDtos.Account("n", "i", "BANK", "CHECKING_ACCOUNT", null, "Conta", null, null, "BRL", null, null))))
                .isEmpty();
        assertThat(MeuPluggyInstitutions.resolve(List.of(bank(null), bank("237"), bank("260/1/1"))))
                .map(MeuPluggyInstitutions.Institution::name).contains("Nubank");
    }

    private static PluggyDtos.Account bank(String transferNumber) {
        return new PluggyDtos.Account("acc", "item", "BANK", "CHECKING_ACCOUNT", "1234", "Conta Corrente", null, null,
                "BRL", null, transferNumber == null ? null : new PluggyDtos.BankData(transferNumber));
    }

    private static PluggyDtos.Account card(String name) {
        return new PluggyDtos.Account("card", "item", "CREDIT", "CREDIT_CARD", "5162", name, null, null,
                "BRL", null, null);
    }
}
