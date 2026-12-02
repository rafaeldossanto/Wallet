import 'package:material_ui/material_ui.dart';

import '../l10n/l10n.dart';
import '../theme/app_theme.dart';

/// How much of a card's limit is used: the blue over a neutral track, and the share above it, on
/// the right. The cards screen and the overview's cards use the same one.
class LimitBar extends StatelessWidget {
  const LimitBar({super.key, required this.used, this.height = 8});

  /// From 0 to 1.
  final double used;
  final double height;

  /// Whole percent; anything above zero shows at least 1%, so a card in use never reads as empty.
  static int percentOf(double used) => used <= 0 ? 0 : (used * 100).round().clamp(1, 100);

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Align(
          alignment: Alignment.centerRight,
          child: Text(context.l10n.cardLimitUsed(percentOf(used)),
              style: theme.textTheme.labelSmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
        ),
        const SizedBox(height: 4),
        LinearProgressIndicator(
          value: used,
          minHeight: height,
          color: context.walletColors.feature,
          backgroundColor: theme.colorScheme.surfaceContainerHighest,
          borderRadius: BorderRadius.circular(height / 2),
        ),
      ],
    );
  }
}
