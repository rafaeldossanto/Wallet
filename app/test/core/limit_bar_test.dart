import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:wallet/core/l10n/app_localizations.dart';
import 'package:wallet/core/theme/app_theme.dart';
import 'package:wallet/core/widgets/limit_bar.dart';

void main() {
  test('the share is a whole percent, and a card in use never reads as empty', () {
    expect(LimitBar.percentOf(0), 0);
    expect(LimitBar.percentOf(0.004), 1);
    expect(LimitBar.percentOf(0.1036), 10);
    expect(LimitBar.percentOf(0.155), 16);
    expect(LimitBar.percentOf(1), 100);
    expect(LimitBar.percentOf(1.2), 100, reason: 'over the limit still fills the bar, no more');
  });

  for (final (name, theme) in [('dark', AppTheme.dark()), ('light', AppTheme.light())]) {
    testWidgets('on the $name theme: the used part in blue over a neutral track, the share above on the right',
        (tester) async {
      await tester.pumpWidget(MaterialApp(
        theme: theme,
        locale: const Locale('pt', 'BR'),
        supportedLocales: AppLocalizations.supportedLocales,
        localizationsDelegates: const [AppLocalizations.delegate, ...GlobalMaterialLocalizations.delegates],
        home: const Scaffold(body: SizedBox(width: 400, child: LimitBar(used: 0.15))),
      ));

      expect(find.text('15% usado'), findsOneWidget);
      final bar = tester.widget<LinearProgressIndicator>(find.byType(LinearProgressIndicator));
      expect(bar.value, 0.15);
      expect(bar.color, theme.extension<WalletColors>()!.feature);
      expect(bar.backgroundColor, theme.colorScheme.surfaceContainerHighest);
      expect(bar.backgroundColor, isNot(theme.extension<WalletColors>()!.highlight), reason: 'no lime left');

      final label = tester.getRect(find.text('15% usado'));
      final track = tester.getRect(find.byType(LinearProgressIndicator));
      expect(label.right, moreOrLessEquals(track.right, epsilon: 1));
      expect(label.bottom, lessThanOrEqualTo(track.top));
    });
  }
}
