package com.wallet.core.provider.pluggy;

import com.wallet.core.provider.FinancialDataProvider;
import com.wallet.core.provider.ProviderAccount;
import com.wallet.core.provider.ProviderBill;
import com.wallet.core.provider.ProviderInvestment;
import com.wallet.core.provider.ProviderItem;
import com.wallet.core.provider.ProviderTransaction;
import com.wallet.core.shared.error.DomainException;
import com.wallet.core.shared.finance.AccountKind;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static java.util.Objects.nonNull;

@Slf4j
@Component
class PluggyFinancialDataProvider implements FinancialDataProvider {

    private final PluggyClient client;

    PluggyFinancialDataProvider(PluggyClient client) {
        this.client = client;
    }

    /**
     * The MeuPluggy connector hides which bank the item is, so for it the accounts are read too (same
     * caller context, so the same audit reason) and the bank they point to replaces the connector's name
     * and logo. If the accounts cannot be read the item is still returned, as the connector.
     */
    @Override
    public ProviderItem findItem(String itemId) {
        PluggyDtos.Item item = client.getItem(itemId);
        boolean isMeuPluggy = nonNull(item.connector())
                && Integer.valueOf(MeuPluggyInstitutions.CONNECTOR_ID).equals(item.connector().id());
        return PluggyMapper.toItem(item, isMeuPluggy ? realBankOf(itemId) : Optional.empty());
    }

    private Optional<MeuPluggyInstitutions.Institution> realBankOf(String itemId) {
        try {
            return MeuPluggyInstitutions.resolve(client.getAccounts(itemId));
        } catch (DomainException ex) {
            log.warn("[PLUGGY] Bank of the MeuPluggy item not read, keeping the connector: item={}", itemId);
            return Optional.empty();
        }
    }

    @Override
    public List<ProviderAccount> listAccounts(String itemId) {
        return client.getAccounts(itemId).stream().map(PluggyMapper::toAccount).toList();
    }

    @Override
    public List<ProviderTransaction> listTransactions(String accountId, AccountKind accountKind,
                                                      LocalDate from, LocalDate to) {
        return client.getTransactions(accountId, from, to).stream()
                .map(transaction -> PluggyMapper.toTransaction(transaction, accountKind))
                .toList();
    }

    @Override
    public List<ProviderBill> listBills(String accountId) {
        return client.getBills(accountId).stream().map(bill -> PluggyMapper.toBill(bill, accountId)).toList();
    }

    @Override
    public List<ProviderInvestment> listInvestments(String itemId) {
        return client.getInvestments(itemId).stream().map(PluggyMapper::toInvestment).toList();
    }

    @Override
    public void deleteItem(String itemId) {
        client.deleteItem(itemId);
    }

    @Override
    public String createConnectToken(String clientUserId, String oauthRedirectUri, String itemId) {
        return client.createConnectToken(clientUserId, oauthRedirectUri, itemId);
    }
}
