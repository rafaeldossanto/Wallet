package com.wallet.core.provider.pluggy;

import lombok.experimental.UtilityClass;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;

/**
 * The MeuPluggy connector (id 200) stands for any bank the user has an account with, and its item
 * says nothing about which one. The bank shows in the item's accounts: {@code bankData.transferNumber}
 * starts with the bank's COMPE code, before the first slash ({@code 237/1234/12345-6}). Cards carry no
 * bank data. Pure: it reads nothing, the adapter fetches the accounts.
 */
@UtilityClass
class MeuPluggyInstitutions {

    static final int CONNECTOR_ID = 200;

    private static final String ICONS = "https://cdn.pluggy.ai/assets/connector-icons/";
    private static final String BANK_ACCOUNT_TYPE = "BANK";
    private static final int MAX_CODE_DIGITS = 4;
    /** XP's two COMPE codes; Rico shares them and is told apart only by what the accounts are called. */
    private static final List<Integer> XP_GROUP_CODES = List.of(102, 348);
    private static final Institution RICO = institution("Rico Investimentos", 205);
    private static final Pattern RICO_WORD = Pattern.compile("(?<![\\p{L}\\p{N}])rico(?![\\p{L}\\p{N}])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Map<Integer, Institution> BY_CODE = Map.ofEntries(
            Map.entry(260, institution("Nubank", 212)),
            Map.entry(237, institution("Bradesco", 203)),
            Map.entry(348, institution("XP", 202)),
            Map.entry(102, institution("XP", 202)),
            Map.entry(341, institution("Itaú", 201)),
            Map.entry(1, institution("Banco do Brasil", 211)),
            Map.entry(33, institution("Santander", 208)),
            Map.entry(104, institution("Caixa", 219)),
            Map.entry(77, institution("Inter", 215)),
            Map.entry(336, institution("C6 Bank", 726)),
            Map.entry(208, institution("BTG Pactual", 214)),
            Map.entry(323, institution("Mercado Pago", 206)),
            Map.entry(380, institution("PicPay", 651)),
            Map.entry(290, institution("PagBank", 692)),
            Map.entry(748, institution("Sicredi", 661)),
            Map.entry(756, institution("Sicoob", 228)),
            Map.entry(536, institution("Neon", 689)),
            Map.entry(41, institution("Banrisul", 659)),
            Map.entry(422, institution("Safra", 629)),
            Map.entry(623, institution("Banco PAN", 657)),
            Map.entry(318, institution("Banco Bmg", 652)),
            Map.entry(335, institution("Banco Digio", 653)),
            Map.entry(655, institution("Banco BV", 716)));

    record Institution(String name, String imageUrl) {
    }

    /**
     * The first bank account (in the order Pluggy sent) whose code is in the table decides. Empty when
     * none is, and the item keeps the connector's own name and logo.
     */
    Optional<Institution> resolve(List<PluggyDtos.Account> accounts) {
        for (PluggyDtos.Account account : accounts) {
            if (!BANK_ACCOUNT_TYPE.equals(account.type())) {
                continue;
            }
            Integer code = bankCodeOf(account.bankData());
            Institution institution = isNull(code) ? null : BY_CODE.get(code);
            if (nonNull(institution)) {
                return Optional.of(XP_GROUP_CODES.contains(code) && anyCalledRico(accounts) ? RICO : institution);
            }
        }
        return Optional.empty();
    }

    /** The digits before the first slash, as a number so {@code 001} and {@code 1} are the same bank. */
    private static Integer bankCodeOf(PluggyDtos.BankData bankData) {
        if (isNull(bankData) || isNull(bankData.transferNumber())) {
            return null;
        }
        String transferNumber = bankData.transferNumber();
        int slash = transferNumber.indexOf('/');
        if (slash < 0) {
            return null;
        }
        String code = transferNumber.substring(0, slash).strip();
        if (code.isEmpty() || code.length() > MAX_CODE_DIGITS || !code.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return null;
        }
        return Integer.valueOf(code);
    }

    private static boolean anyCalledRico(List<PluggyDtos.Account> accounts) {
        return accounts.stream().anyMatch(account -> isRico(account.name()) || isRico(account.marketingName()));
    }

    private static boolean isRico(String name) {
        return nonNull(name) && RICO_WORD.matcher(name).find();
    }

    private static Institution institution(String name, int icon) {
        return new Institution(name, ICONS + icon + ".svg");
    }
}
