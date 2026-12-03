import '../api/json.dart';
import '../money/money.dart';

/// A charge that came back in the same credit card month after month; found by the server.
/// [amount] is the last charge.
class MonthlySubscription {
  const MonthlySubscription({
    required this.id,
    required this.name,
    required this.accountId,
    required this.amount,
    required this.dayOfMonth,
    required this.months,
    required this.lastChargedOn,
    this.category,
  });

  factory MonthlySubscription.fromJson(Json json) => MonthlySubscription(
        id: json.string('id'),
        name: json.string('name'),
        accountId: json.string('accountId'),
        amount: json.money('amount'),
        dayOfMonth: json.integer('dayOfMonth'),
        months: json.integer('months'),
        lastChargedOn: json.date('lastChargedOn'),
        category: json.stringOrNull('category'),
      );

  final String id;
  final String name;
  final String accountId;
  final Money amount;
  final int dayOfMonth;
  final int months;
  final DateTime lastChargedOn;
  final String? category;
}

/// A card purchase the user marked as a yearly plan.
class AnnualSubscription {
  const AnnualSubscription({
    required this.id,
    required this.transactionId,
    required this.name,
    required this.accountId,
    required this.amount,
    required this.chargedOn,
    required this.nextRenewal,
  });

  factory AnnualSubscription.fromJson(Json json) => AnnualSubscription(
        id: json.string('id'),
        transactionId: json.string('transactionId'),
        name: json.string('name'),
        accountId: json.string('accountId'),
        amount: json.money('amount'),
        chargedOn: json.date('chargedOn'),
        nextRenewal: json.date('nextRenewal'),
      );

  final String id;
  final String transactionId;
  final String name;
  final String accountId;
  final Money amount;
  final DateTime chargedOn;
  final DateTime nextRenewal;
}

/// What the cards are charged on a regular basis: [monthly] by day of the month and [annual] by
/// the next renewal, as the server sends them.
class Subscriptions {
  const Subscriptions({
    required this.monthly,
    required this.annual,
    required this.monthlyTotal,
    required this.annualTotal,
  });

  factory Subscriptions.fromJson(Json json) => Subscriptions(
        monthly: [for (final item in json.list('monthly')) MonthlySubscription.fromJson(item)],
        annual: [for (final item in json.list('annual')) AnnualSubscription.fromJson(item)],
        monthlyTotal: json.money('monthlyTotal'),
        annualTotal: json.money('annualTotal'),
      );

  final List<MonthlySubscription> monthly;
  final List<AnnualSubscription> annual;
  final Money monthlyTotal;
  final Money annualTotal;

  bool get isEmpty => monthly.isEmpty && annual.isEmpty;

  /// The yearly plan made of this card purchase, if the user marked it.
  AnnualSubscription? annualOf(String transactionId) {
    for (final subscription in annual) {
      if (subscription.transactionId == transactionId) {
        return subscription;
      }
    }
    return null;
  }
}
