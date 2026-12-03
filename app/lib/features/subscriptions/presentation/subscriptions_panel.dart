import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../../core/format/dates.dart';
import '../../../core/l10n/l10n.dart';
import '../../../core/models/subscription.dart';
import '../../../core/money/money.dart';
import '../../../core/state/loadable.dart';
import '../../../core/widgets/common.dart';
import '../../../core/widgets/loadable_view.dart';
import 'subscriptions_controller.dart';

/// What the cards are charged every month, by card, with the total, and the yearly plans the
/// user marked in the statement. A failure shows inside the panel only.
class SubscriptionsPanel extends StatelessWidget {
  const SubscriptionsPanel({super.key, required this.cardLabels});

  /// Card account id to the card's name, to say which card each charge is on. The map's order is
  /// the order of the cards on the screen, and the groups follow it.
  final Map<String, String> cardLabels;

  @override
  Widget build(BuildContext context) {
    final controller = context.watch<SubscriptionsController>();
    return SectionCard(
      title: context.l10n.subscriptionsTitle,
      child: switch (controller.state) {
        Loading<Subscriptions>() => const Padding(
            padding: EdgeInsets.symmetric(vertical: 24),
            child: Center(child: CircularProgressIndicator()),
          ),
        Failed<Subscriptions>(:final error) => ErrorView(error: error, onRetry: controller.load),
        Loaded<Subscriptions>(:final value) => _Content(subscriptions: value, cardLabels: cardLabels),
      },
    );
  }
}

class _Content extends StatelessWidget {
  const _Content({required this.subscriptions, required this.cardLabels});

  final Subscriptions subscriptions;
  final Map<String, String> cardLabels;

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final theme = Theme.of(context);
    final monthly = subscriptions.monthly;
    final annual = subscriptions.annual;
    final muted = theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (subscriptions.isEmpty) Text(l10n.subscriptionsEmpty),
        if (monthly.isNotEmpty) ...[
          Text(l10n.subscriptionsPerMonth(subscriptions.monthlyTotal.format()), style: theme.textTheme.headlineSmall),
          const SizedBox(height: 4),
          Text(l10n.subscriptionsCount(monthly.length), style: muted),
          for (final group in _groupByCard(monthly, cardLabels.keys.toList())) ...[
            const SizedBox(height: 16),
            _CardGroup(
              label: cardLabels[group.accountId] ?? l10n.subscriptionsUnknownCard,
              subtotal: group.items.map((item) => item.amount).sum(),
              items: group.items,
            ),
          ],
        ],
        if (annual.isNotEmpty) ...[
          if (monthly.isNotEmpty) const Divider(height: 32),
          Text(l10n.subscriptionsAnnual, style: theme.textTheme.titleSmall),
          for (final subscription in annual)
            _AnnualRow(
                subscription: subscription,
                cardLabel: cardLabels[subscription.accountId] ?? l10n.subscriptionsUnknownCard),
        ] else ...[
          SizedBox(height: subscriptions.isEmpty ? 8 : 16),
          Text(l10n.subscriptionsAnnualHint, style: muted),
        ],
      ],
    );
  }

  /// The cards in [cardOrder]; one that is not there goes last, in the order the server's list
  /// first meets it. Inside each, the server's order (by day of the month).
  static List<_Group> _groupByCard(List<MonthlySubscription> monthly, List<String> cardOrder) {
    final groups = <String, List<MonthlySubscription>>{};
    for (final subscription in monthly) {
      groups.putIfAbsent(subscription.accountId, () => []).add(subscription);
    }
    final known = [for (final accountId in cardOrder) if (groups.containsKey(accountId)) accountId];
    final unknown = [for (final accountId in groups.keys) if (!cardOrder.contains(accountId)) accountId];
    return [for (final accountId in [...known, ...unknown]) _Group(accountId, groups[accountId]!)];
  }
}

class _Group {
  const _Group(this.accountId, this.items);

  final String accountId;
  final List<MonthlySubscription> items;
}

class _CardGroup extends StatelessWidget {
  const _CardGroup({required this.label, required this.subtotal, required this.items});

  final String label;
  final Money subtotal;
  final List<MonthlySubscription> items;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            const Icon(Icons.credit_card_outlined, size: 18),
            const SizedBox(width: 8),
            Expanded(child: Text(label, style: theme.textTheme.titleSmall)),
            MoneyText(subtotal, style: theme.textTheme.titleSmall),
          ],
        ),
        for (final item in items) _MonthlyRow(subscription: item),
      ],
    );
  }
}

class _MonthlyRow extends StatelessWidget {
  const _MonthlyRow({required this.subscription});

  final MonthlySubscription subscription;

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    return ListTile(
      contentPadding: EdgeInsets.zero,
      title: Text(subscription.name, maxLines: 1, overflow: TextOverflow.ellipsis),
      subtitle: Text(l10n.subscriptionsEveryDay(subscription.dayOfMonth)),
      trailing: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          MoneyText(subscription.amount, style: Theme.of(context).textTheme.bodyLarge),
          PopupMenuButton<void>(
            itemBuilder: (context) => [
              PopupMenuItem(onTap: () => _hide(context), child: Text(l10n.subscriptionNotOne)),
            ],
          ),
        ],
      ),
    );
  }

  Future<void> _hide(BuildContext context) async {
    final controller = context.read<SubscriptionsController>();
    final messenger = ScaffoldMessenger.of(context);
    final l10n = context.l10n;
    final error = await controller.hide(subscription.id);
    if (error != null) {
      messenger.showSnackBar(SnackBar(content: Text(l10n.errorMessage(error))));
      return;
    }
    messenger.showSnackBar(SnackBar(
      content: Text(l10n.subscriptionRemoved),
      action: SnackBarAction(
        label: l10n.actionUndo,
        onPressed: () async {
          final undoError = await controller.unhide(subscription.id);
          if (undoError != null) {
            messenger.showSnackBar(SnackBar(content: Text(l10n.errorMessage(undoError))));
          }
        },
      ),
    ));
  }
}

class _AnnualRow extends StatelessWidget {
  const _AnnualRow({required this.subscription, required this.cardLabel});

  final AnnualSubscription subscription;
  final String cardLabel;

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    return ListTile(
      contentPadding: EdgeInsets.zero,
      title: Text(subscription.name, maxLines: 1, overflow: TextOverflow.ellipsis),
      subtitle: Text('$cardLabel\n${l10n.subscriptionsRenewsOn(Dates.short(subscription.nextRenewal))}'),
      isThreeLine: true,
      trailing: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          MoneyText(subscription.amount, style: Theme.of(context).textTheme.bodyLarge),
          PopupMenuButton<void>(
            itemBuilder: (context) => [
              PopupMenuItem(onTap: () => _unmark(context), child: Text(l10n.subscriptionUnmarkAnnual)),
            ],
          ),
        ],
      ),
    );
  }

  Future<void> _unmark(BuildContext context) async {
    // The row is gone once the list reloads: what the message needs is taken before.
    final controller = context.read<SubscriptionsController>();
    final messenger = ScaffoldMessenger.of(context);
    final l10n = context.l10n;
    final error = await controller.unmarkAnnual(subscription.id);
    if (error != null) {
      messenger.showSnackBar(SnackBar(content: Text(l10n.errorMessage(error))));
    }
  }
}
