import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../../core/format/categories.dart';
import '../../../core/format/dates.dart';
import '../../../core/l10n/l10n.dart';
import '../../../core/money/money.dart';
import '../../../core/state/loadable.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/common.dart';
import '../data/calendar_api.dart';
import 'calendar_controller.dart';

/// The month's days on a see-through blue card, shaded by how much was spent; tap one to see what it was.
class SpendingCalendarCard extends StatelessWidget {
  const SpendingCalendarCard({super.key});

  /// How much of the blue tints the card: enough to set it apart, little enough to see the page through it.
  static const tint = 0.12;

  @override
  Widget build(BuildContext context) {
    final controller = context.watch<CalendarController>();
    final colors = context.walletColors;
    final l10n = context.l10n;
    final theme = Theme.of(context);
    final ink = theme.colorScheme.onSurface;
    return Card(
      color: colors.feature.withValues(alpha: tint),
      elevation: 0,
      shadowColor: Colors.transparent,
      surfaceTintColor: Colors.transparent,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(24),
        side: BorderSide(color: colors.feature.withValues(alpha: 0.35)),
      ),
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Expanded(
                  child: Text(l10n.calendarTitle, style: theme.textTheme.titleMedium?.copyWith(color: ink)),
                ),
                _MonthStepper(controller: controller),
              ],
            ),
            const SizedBox(height: 8),
            switch (controller.monthState) {
              Loading<CalendarMonth>() => SizedBox(
                  height: 210,
                  child: Center(child: CircularProgressIndicator(color: colors.feature)),
                ),
              Failed<CalendarMonth>(:final error) => SizedBox(
                  height: 210,
                  child: Center(
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Text(l10n.errorMessage(error), textAlign: TextAlign.center, style: TextStyle(color: ink)),
                        const SizedBox(height: 12),
                        OutlinedButton(
                          style: OutlinedButton.styleFrom(foregroundColor: ink, side: BorderSide(color: ink)),
                          onPressed: controller.load,
                          child: Text(l10n.actionRetry),
                        ),
                      ],
                    ),
                  ),
                ),
              Loaded<CalendarMonth>(:final value) => _MonthGrid(controller: controller, calendar: value),
            },
          ],
        ),
      ),
    );
  }
}

class _MonthStepper extends StatelessWidget {
  const _MonthStepper({required this.controller});

  final CalendarController controller;

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final ink = Theme.of(context).colorScheme.onSurface;
    final month = controller.month;
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        IconButton(
          tooltip: l10n.monthPrevious,
          color: ink,
          onPressed: () => controller.setMonth(DateTime(month.year, month.month - 1)),
          icon: const Icon(Icons.chevron_left),
        ),
        Text(Dates.month(month), style: Theme.of(context).textTheme.labelLarge?.copyWith(color: ink)),
        IconButton(
          tooltip: l10n.monthNext,
          color: ink,
          disabledColor: ink.withValues(alpha: 0.3),
          onPressed: controller.isCurrentMonth ? null : () => controller.setMonth(DateTime(month.year, month.month + 1)),
          icon: const Icon(Icons.chevron_right),
        ),
      ],
    );
  }
}

class _MonthGrid extends StatelessWidget {
  const _MonthGrid({required this.controller, required this.calendar});

  /// Each week is this tall however wide the card gets: the days spread across the width instead
  /// of growing, and each day's circle is as big as the row.
  static const dayHeight = 36.0;
  static const daySpacing = 2.0;

  final CalendarController controller;
  final CalendarMonth calendar;

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final theme = Theme.of(context);
    final ink = theme.colorScheme.onSurface;
    final month = controller.month;
    final first = DateTime(month.year, month.month);
    // Brazilian calendars start on Sunday: DateTime.weekday is 7 for Sunday.
    final leading = first.weekday % 7;
    final daysInMonth = Dates.lastOfMonth(month).day;
    final busiest = calendar.busiest;
    final weekdays = DateFormat.EEEEE(Dates.locale).dateSymbols.NARROWWEEKDAYS;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            for (final weekday in weekdays)
              Expanded(
                child: Text(weekday.toUpperCase(),
                    textAlign: TextAlign.center,
                    style: theme.textTheme.labelSmall?.copyWith(color: ink.withValues(alpha: 0.7))),
              ),
          ],
        ),
        const SizedBox(height: 6),
        LayoutBuilder(
          builder: (context, constraints) {
            final dayWidth = (constraints.maxWidth - daySpacing * 6) / 7;
            return GridView.count(
              crossAxisCount: 7,
              childAspectRatio: dayWidth / dayHeight,
              shrinkWrap: true,
              physics: const NeverScrollableScrollPhysics(),
              mainAxisSpacing: daySpacing,
              crossAxisSpacing: daySpacing,
              children: [
                for (var blank = 0; blank < leading; blank++) const SizedBox.shrink(),
                for (var day = 1; day <= daysInMonth; day++)
                  _DayCell(
                    date: DateTime(month.year, month.month, day),
                    spending: calendar.dayOf(DateTime(month.year, month.month, day)),
                    busiest: busiest,
                    controller: controller,
                  ),
              ],
            );
          },
        ),
        const SizedBox(height: 8),
        Row(
          children: [
            Expanded(
              child: Text(
                l10n.calendarSummary(calendar.days.length),
                style: theme.textTheme.bodySmall?.copyWith(color: ink.withValues(alpha: 0.8)),
              ),
            ),
            MoneyText(calendar.total, style: theme.textTheme.titleMedium?.copyWith(color: ink)),
          ],
        ),
        const SizedBox(height: 4),
        Text(
          controller.selected == null ? l10n.calendarHintPick : l10n.calendarHintUnpick,
          style: theme.textTheme.labelSmall?.copyWith(color: ink.withValues(alpha: 0.65)),
        ),
      ],
    );
  }
}

/// A day: a deeper blue the more was spent, lime when picked, ringed when it is today.
class _DayCell extends StatelessWidget {
  const _DayCell({required this.date, required this.spending, required this.busiest, required this.controller});

  final DateTime date;
  final CalendarDay? spending;
  final Money busiest;
  final CalendarController controller;

  @override
  Widget build(BuildContext context) {
    final colors = context.walletColors;
    final theme = Theme.of(context);
    final onSurface = theme.colorScheme.onSurface;
    final selected = controller.selected == date;
    final future = date.isAfter(controller.today);
    final today = date == controller.today;
    final share = spending == null ? 0.0 : spending!.total.shareOf(busiest);
    final heat = colors.feature.withValues(alpha: 0.25 + 0.65 * share);
    final background = selected
        ? colors.highlight
        : spending == null
            ? Colors.transparent
            : heat;
    // On a deep blue the number turns white; on a light one it keeps the theme's text color.
    final onHeat = ThemeData.estimateBrightnessForColor(Color.alphaBlend(heat, theme.colorScheme.surface)) == Brightness.dark
        ? Colors.white
        : onSurface;
    final foreground = selected
        ? colors.onHighlight
        : spending == null
            ? onSurface.withValues(alpha: future ? 0.3 : 0.65)
            : onHeat;
    final label = spending == null
        ? context.l10n.calendarDayNoSpending(Dates.dayMonth(date))
        : context.l10n.calendarDaySpending(Dates.dayMonth(date), spending!.total.format());
    return Semantics(
      button: !future,
      selected: selected,
      label: label,
      excludeSemantics: true,
      child: Tooltip(
        message: future ? '' : label,
        // The week's row is wider than tall: the day is a circle as tall as the row, in its middle.
        child: Center(
          child: AspectRatio(
            aspectRatio: 1,
            child: InkWell(
              customBorder: const CircleBorder(),
              onTap: future ? null : () => controller.toggle(date),
              child: Container(
                alignment: Alignment.center,
                decoration: BoxDecoration(
                  color: background,
                  shape: BoxShape.circle,
                  border: today && !selected ? Border.all(color: colors.feature, width: 1.5) : null,
                ),
                child: Text(
                  '${date.day}',
                  style: theme.textTheme.labelMedium?.copyWith(
                        color: foreground,
                        fontWeight: spending == null ? FontWeight.w400 : FontWeight.w700,
                      ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// What was spent in the period the calendar shows: the picked day, or the whole month when no
/// day is picked; each line with its bank and account.
class SpendingListCard extends StatelessWidget {
  const SpendingListCard({super.key});

  @override
  Widget build(BuildContext context) {
    final controller = context.watch<CalendarController>();
    final l10n = context.l10n;
    final theme = Theme.of(context);
    final selected = controller.selected;
    final calendar = switch (controller.monthState) {
      Loaded<CalendarMonth>(:final value) => value,
      _ => null,
    };
    final total = selected == null ? calendar?.total : calendar?.dayOf(selected)?.total;
    final moreError = controller.moreError;
    return SectionCard(
      title: l10n.calendarListTitle(
          selected == null ? Dates.month(controller.month) : Dates.dayHeader(selected, l10n, now: controller.today)),
      trailing: total == null || total.isZero ? null : MoneyText(total, inflow: false, style: theme.textTheme.titleMedium),
      flush: true,
      child: switch (controller.listState) {
        Loading<List<SpendingItem>>() => const Padding(
            padding: EdgeInsets.all(24),
            child: Center(child: CircularProgressIndicator()),
          ),
        Failed<List<SpendingItem>>(:final error) => Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: Row(
              children: [
                Expanded(child: Text(l10n.errorMessage(error))),
                TextButton(onPressed: controller.refresh, child: Text(l10n.actionRetry)),
              ],
            ),
          ),
        Loaded<List<SpendingItem>>(:final value) => value.isEmpty
            ? Padding(
                padding: const EdgeInsets.symmetric(horizontal: 16),
                child: Text(selected == null ? l10n.calendarMonthEmpty : l10n.calendarDayEmpty),
              )
            : Column(
                children: [
                  for (final item in value) _SpendingItemTile(item: item, showDate: selected == null),
                  if (controller.isLoadingMore)
                    const Padding(padding: EdgeInsets.all(16), child: CircularProgressIndicator())
                  else if (moreError != null)
                    TextButton(onPressed: controller.loadMore, child: Text(l10n.errorMessage(moreError)))
                  else if (controller.hasMore)
                    TextButton(onPressed: controller.loadMore, child: Text(l10n.actionSeeMore)),
                ],
              ),
      },
    );
  }
}

class _SpendingItemTile extends StatelessWidget {
  const _SpendingItemTile({required this.item, required this.showDate});

  final SpendingItem item;

  /// Over a month each line says its day; within a day it would only repeat the title.
  final bool showDate;

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final theme = Theme.of(context);
    final where = [?item.institutionName, ?item.accountName].join(' · ');
    final details = [
      if (showDate) Dates.dayMonth(item.bookedOn),
      if (where.isNotEmpty) where,
      Categories.label(item.category),
    ].join(' · ');
    final installment = item.installment;
    return ListTile(
      leading: InstitutionAvatar(name: item.institutionName ?? item.accountName, imageUrl: item.institutionImageUrl),
      title: Text(item.description, maxLines: 1, overflow: TextOverflow.ellipsis),
      subtitle: Text(details, maxLines: 1, overflow: TextOverflow.ellipsis),
      trailing: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        crossAxisAlignment: CrossAxisAlignment.end,
        children: [
          MoneyText(item.amount, inflow: false, style: theme.textTheme.bodyLarge),
          if (item.pending || installment != null)
            Text(
              [if (installment != null) l10n.transactionInstallment(installment), if (item.pending) l10n.transactionPending]
                  .join(' · '),
              style: theme.textTheme.labelSmall?.copyWith(color: theme.colorScheme.onSurfaceVariant),
            ),
        ],
      ),
    );
  }
}
