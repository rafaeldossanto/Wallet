package com.wallet.core.banking.mapper;

import com.wallet.core.banking.AccountSummary;
import com.wallet.core.banking.BankingExport;
import com.wallet.core.banking.CardBill;
import com.wallet.core.banking.CardBillItem;
import com.wallet.core.banking.RecurringCardCharge;
import com.wallet.core.banking.RecurringDebit;
import com.wallet.core.banking.TransactionDetail;
import com.wallet.core.banking.dto.AccountResponse;
import com.wallet.core.banking.dto.BillResponse;
import com.wallet.core.banking.dto.CreditCardResponse;
import com.wallet.core.banking.dto.TransactionResponse;
import com.wallet.core.banking.entity.Account;
import com.wallet.core.banking.entity.AccountTransaction;
import com.wallet.core.banking.entity.BalanceSnapshot;
import com.wallet.core.banking.entity.CreditCardBill;
import com.wallet.core.shared.finance.Direction;
import com.wallet.core.shared.money.Money;
import lombok.experimental.UtilityClass;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import static java.util.Objects.isNull;

@UtilityClass
public class BankingReadMapper {

    /** Purchases first, largest first, then refunds: what weighs most on the bill on top. */
    private static final Comparator<CardBillItem> HEAVIEST_FIRST = Comparator
            .comparing((CardBillItem item) -> Direction.INFLOW.equals(item.direction()))
            .thenComparing(CardBillItem::amount, Comparator.reverseOrder())
            .thenComparing(CardBillItem::date)
            .thenComparing(CardBillItem::transactionId);

    public AccountResponse toResponse(Account account) {
        return new AccountResponse(account.getId(), account.getConnectionId(), account.getKind(), account.getName(),
                account.getNumberLastDigits(), account.getCurrencyCode(), account.getBalance(),
                account.getCreditLimit(), account.getAvailableCredit(), account.getUpdatedAt());
    }

    public AccountSummary toSummary(Account account) {
        return new AccountSummary(account.getId(), account.getConnectionId(), account.getKind(), account.getName(),
                account.getNumberLastDigits(), account.getCurrencyCode(), account.getBalance(),
                account.getCreditLimit(), account.getAvailableCredit());
    }

    public TransactionResponse toResponse(AccountTransaction transaction) {
        return new TransactionResponse(transaction.getId(), transaction.getAccountId(), transaction.getBookedOn(),
                transaction.getDescription(), transaction.getAmount(), transaction.getDirection(),
                transaction.getStatus(), transaction.getCategory(), transaction.getInstallmentNumber(),
                transaction.getInstallmentTotal());
    }

    public BankingExport toExport(List<Account> accounts, List<BalanceSnapshot> balances,
                                  List<AccountTransaction> transactions, List<CreditCardBill> bills) {
        return new BankingExport(
                accounts.stream().map(BankingReadMapper::toSummary).toList(),
                balances.stream()
                        .map(snapshot -> new BankingExport.Balance(snapshot.getAccountId(), snapshot.getSnapshotDate(),
                                snapshot.getBalance()))
                        .toList(),
                transactions.stream()
                        .map(transaction -> new BankingExport.Transaction(transaction.getId(), transaction.getAccountId(),
                                transaction.getBookedOn(), transaction.getDescription(), transaction.getAmount(),
                                transaction.getDirection(), transaction.getStatus(), transaction.getCategory(),
                                transaction.getInstallmentNumber(), transaction.getInstallmentTotal()))
                        .toList(),
                bills.stream()
                        .map(bill -> new BankingExport.Bill(bill.getId(), bill.getAccountId(), bill.getDueDate(),
                                bill.getClosingDate(), bill.getTotalAmount(), bill.getMinimumPayment(), bill.getCurrencyCode()))
                        .toList());
    }

    public BillResponse toResponse(CreditCardBill bill) {
        if (isNull(bill)) {
            return null;
        }
        return new BillResponse(bill.getId(), bill.getDueDate(), bill.getClosingDate(), bill.getTotalAmount(),
                bill.getMinimumPayment(), bill.getCurrencyCode());
    }

    public CreditCardResponse toCardResponse(Account card, CreditCardBill currentBill) {
        return new CreditCardResponse(card.getId(), card.getConnectionId(), card.getName(), card.getNumberLastDigits(),
                card.getCurrencyCode(), card.getCreditLimit(), card.getAvailableCredit(), card.getBalance(),
                toResponse(currentBill));
    }

    public CardBill toCardBill(Account card, LocalDate dueDate, LocalDate closingDate, Money total, boolean open,
                               List<AccountTransaction> items) {
        return new CardBill(card.getId(), card.getConnectionId(), card.getName(), card.getNumberLastDigits(), dueDate,
                closingDate, total, open, items.stream().map(BankingReadMapper::toBillItem).sorted(HEAVIEST_FIRST).toList());
    }

    /** @param latest the series' latest debit: its description and category speak for the series */
    public RecurringDebit toRecurringDebit(AccountTransaction latest, String descriptionKey, int dayOfMonth, Money amount,
                                           int months) {
        return new RecurringDebit(latest.getDescription(), descriptionKey, latest.getCategory(), dayOfMonth, amount, months,
                latest.getBookedOn());
    }

    /** @param latest the series' latest charge: its description, category and amount speak for the series */
    public RecurringCardCharge toRecurringCardCharge(AccountTransaction latest, String descriptionKey, int dayOfMonth,
                                                     int months) {
        return new RecurringCardCharge(latest.getAccountId(), latest.getDescription(), descriptionKey, latest.getCategory(),
                dayOfMonth, latest.getAmount(), months, latest.getBookedOn());
    }

    public TransactionDetail toDetail(AccountTransaction transaction, Account account) {
        return new TransactionDetail(transaction.getId(), transaction.getAccountId(), account.getKind().isCreditCard(),
                transaction.getDescription(), transaction.getAmount(), transaction.getDirection(), transaction.getBookedOn(),
                transaction.getInstallmentTotal());
    }

    public CardBillItem toBillItem(AccountTransaction transaction) {
        return new CardBillItem(transaction.getId(), transaction.getBookedOn(), transaction.getDescription(),
                transaction.getAmount(), transaction.getDirection(), transaction.getCategory(),
                transaction.getInstallmentNumber(), transaction.getInstallmentTotal());
    }
}
