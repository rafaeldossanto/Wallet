import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';
import 'package:wallet/app.dart';
import 'package:wallet/core/api/json.dart';
import 'package:wallet/core/l10n/l10n.dart';
import 'package:wallet/core/models/subscription.dart';
import 'package:wallet/core/state/data_changes.dart';
import 'package:wallet/core/theme/app_theme.dart';
import 'package:wallet/features/subscriptions/data/subscriptions_api.dart';
import 'package:wallet/features/subscriptions/presentation/subscriptions_controller.dart';
import 'package:wallet/features/transactions/data/transactions_api.dart';
import 'package:wallet/features/transactions/presentation/transactions_controller.dart';
import 'package:wallet/features/transactions/presentation/transactions_screen.dart';

import '../support/fake_bff.dart';
import '../support/fixtures.dart';

void main() {
  setUpAll(setUpLocale);

  late FakeBff bff;

  setUp(() => bff = FakeBff());

  group('the contract', () {
    test('parses monthly and annual, with money as text and dates as ISO', () {
      final parsed = Subscriptions.fromJson(Json.of(Fixtures.subscriptions()));

      expect(parsed.monthly.map((item) => item.name), ['STREAMING VIDEO', 'MUSICA PREMIUM', 'NUVEM FOTOS']);
      final first = parsed.monthly.first;
      expect(first.id, 'm-1');
      expect(first.accountId, Fixtures.cardId);
      expect(first.amount.format(), 'R\$ 39,90');
      expect(first.dayOfMonth, 5);
      expect(first.months, 4);
      expect(first.lastChargedOn, DateTime(2026, 11, 5));
      expect(first.category, isNull);
      expect(parsed.monthly.last.category, 'Digital services');
      final annual = parsed.annual.single;
      expect(annual.transactionId, 'tx-annual');
      expect(annual.chargedOn, DateTime(2026, 3, 10));
      expect(annual.nextRenewal, DateTime(2027, 3, 10));
      expect(parsed.monthlyTotal.format(), 'R\$ 71,70');
      expect(parsed.annualTotal.format(), 'R\$ 199,00');
      expect(parsed.annualOf('tx-annual')?.id, 'a-1');
      expect(parsed.annualOf('tx-other'), isNull);
    });

    test('empty lists are an empty answer', () {
      final parsed = Subscriptions.fromJson(
          Json.of({'monthly': <Object>[], 'annual': <Object>[], 'monthlyTotal': '0.00', 'annualTotal': '0.00'}));

      expect(parsed.monthly, isEmpty);
      expect(parsed.annual, isEmpty);
      expect(parsed.isEmpty, isTrue);
      expect(parsed.monthlyTotal.isZero, isTrue);
    });
  });

  /// The cards screen's own list: the cards sit in a list of their own (to be dragged), inside it.
  final screenList = find.descendant(of: find.byType(RefreshIndicator), matching: find.byType(Scrollable)).first;

  Future<void> openApp(WidgetTester tester, {Size size = const Size(400, 860)}) async {
    tester.view.physicalSize = size;
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(WalletApp(dependencies: fakeDependencies(bff)));
    await tester.pumpAndSettle();
  }

  /// The two cards of [Fixtures.subscriptions]: the demo card and a second one.
  void cardsAndSubscriptions({Object? subscriptions}) {
    bff.signedIn();
    bff.json('GET', '/api/home', Fixtures.home());
    bff.json('GET', '/api/cards', [
      Fixtures.card(),
      Fixtures.card(accountId: Fixtures.secondCardId, name: 'Cartão Roxo', digits: '4821'),
    ]);
    bff.json('GET', '/api/subscriptions', subscriptions ?? Fixtures.subscriptions());
  }

  group('cards screen', () {
    testWidgets('wide: the panel is to the right of the cards, filling the width', (tester) async {
      cardsAndSubscriptions();
      await openApp(tester, size: const Size(1280, 900));
      await tester.tap(find.byTooltip('Cartões'));
      await tester.pumpAndSettle();

      final cards = tester.getTopLeft(find.text('Vencimento').first);
      final panel = tester.getTopLeft(find.text('Assinaturas'));
      expect(panel.dx, greaterThan(cards.dx + 400));
      // Starts at the top, beside the first card, not under the cards.
      expect(panel.dy, lessThan(tester.getTopLeft(find.text('Cartão Roxo •••• 4821').last).dy));
    });

    testWidgets('on a phone the panel comes first and the cards below', (tester) async {
      cardsAndSubscriptions();
      await openApp(tester);
      await tester.tap(find.descendant(of: find.byType(NavigationBar), matching: find.text('Cartões')));
      await tester.pumpAndSettle();

      expect(tester.getTopLeft(find.text('Assinaturas')).dy, lessThan(tester.getTopLeft(find.text('Cartão Demo •••• 5162').first).dy));
      await tester.scrollUntilVisible(find.text('Vencimento').first, 300, scrollable: screenList);
      expect(find.text('Vencimento'), findsWidgets);
    });

    testWidgets('shows the monthly total and count, and each card with its subtotal', (tester) async {
      cardsAndSubscriptions();
      await openApp(tester, size: const Size(1280, 1400));
      await tester.tap(find.byTooltip('Cartões'));
      await tester.pumpAndSettle();

      expect(find.text('R\$ 71,70 por mês'), findsOneWidget);
      expect(find.text('3 assinaturas'), findsOneWidget);
      // Group headers (the card's label) with the subtotal of that card: 39.90 + 9.90 and 21.90.
      expect(find.text('R\$ 49,80'), findsOneWidget);
      expect(find.text('R\$ 21,90'), findsWidgets);
      expect(find.text('STREAMING VIDEO'), findsOneWidget);
      expect(find.text('NUVEM FOTOS'), findsOneWidget);
      expect(find.text('MUSICA PREMIUM'), findsOneWidget);
      expect(find.text('Todo dia 5'), findsOneWidget);
      expect(find.text('Todo dia 12'), findsOneWidget);
      // The two charges on the demo card sit under its header, the other under the second card's.
      final demoHeader = tester.getTopLeft(find.text('R\$ 49,80')).dy;
      expect(tester.getTopLeft(find.text('STREAMING VIDEO')).dy, greaterThan(demoHeader));
      expect(tester.getTopLeft(find.text('NUVEM FOTOS')).dy, greaterThan(tester.getTopLeft(find.text('STREAMING VIDEO')).dy));
      expect(tester.getTopLeft(find.text('MUSICA PREMIUM')).dy, greaterThan(tester.getTopLeft(find.text('NUVEM FOTOS')).dy));
      // Yearly: name, card, amount and when it renews; the hint only shows without them.
      expect(find.text('Anuais'), findsOneWidget);
      expect(find.text('CLUBE ANUAL'), findsOneWidget);
      expect(find.textContaining('Renova em 10/03/2027'), findsOneWidget);
      expect(find.text('R\$ 199,00'), findsOneWidget);
      expect(find.text('Plano anual? Marque a compra no Extrato.'), findsNothing);
    });

    testWidgets('a card the list does not know is called "Cartão"', (tester) async {
      cardsAndSubscriptions(
          subscriptions: Fixtures.subscriptions(
              monthly: [Fixtures.monthlySubscription('m-9', 'STREAMING VIDEO', '39.90', 5, accountId: 'card-gone')],
              monthlyTotal: '39.90',
              annual: []));
      await openApp(tester, size: const Size(1280, 1400));
      await tester.tap(find.byTooltip('Cartões'));
      await tester.pumpAndSettle();

      expect(find.text('1 assinatura'), findsOneWidget);
      expect(find.text('Cartão'), findsWidgets);
      expect(find.text('Plano anual? Marque a compra no Extrato.'), findsOneWidget);
    });

    testWidgets('with none, says how one shows up, and the hint to mark a yearly one', (tester) async {
      cardsAndSubscriptions(
          subscriptions: Fixtures.subscriptions(monthly: [], annual: [], monthlyTotal: '0.00', annualTotal: '0.00'));
      await openApp(tester, size: const Size(1280, 1400));
      await tester.tap(find.byTooltip('Cartões'));
      await tester.pumpAndSettle();

      expect(find.text('Nenhuma assinatura nos cartões ainda. Uma cobrança mensal aparece aqui a partir da segunda vez no mesmo cartão.'),
          findsOneWidget);
      expect(find.text('Plano anual? Marque a compra no Extrato.'), findsOneWidget);
    });

    testWidgets('"Não é assinatura" hides it, and "Desfazer" brings it back', (tester) async {
      cardsAndSubscriptions();
      final hidden = <String>{};
      bff.on('GET', '/api/subscriptions', (_) async {
        final all = Fixtures.subscriptions();
        final monthly = [for (final item in all['monthly']! as List) if (!hidden.contains((item as Map)['id'])) item as Map<String, Object?>];
        return FakeResponse({...all, 'monthly': monthly, 'monthlyTotal': hidden.isEmpty ? '71.70' : '61.80'});
      });
      bff.on('POST', '/api/subscriptions/hidden/m-3', (_) async {
        hidden.add('m-3');
        return const FakeResponse(null, status: 204);
      });
      bff.on('DELETE', '/api/subscriptions/hidden/m-3', (_) async {
        hidden.remove('m-3');
        return const FakeResponse(null, status: 204);
      });
      await openApp(tester, size: const Size(1280, 1400));
      await tester.tap(find.byTooltip('Cartões'));
      await tester.pumpAndSettle();

      final row = find.widgetWithText(ListTile, 'NUVEM FOTOS');
      await tester.tap(find.descendant(of: row, matching: find.byType(PopupMenuButton<void>)));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Não é assinatura'));
      await tester.pumpAndSettle();

      expect(bff.calls('POST', '/api/subscriptions/hidden/m-3'), hasLength(1));
      expect(find.text('NUVEM FOTOS'), findsNothing);
      expect(find.text('R\$ 61,80 por mês'), findsOneWidget);
      expect(find.text('Removida das assinaturas'), findsOneWidget);

      await tester.tap(find.text('Desfazer'));
      await tester.pumpAndSettle();

      expect(bff.calls('DELETE', '/api/subscriptions/hidden/m-3'), hasLength(1));
      expect(find.text('NUVEM FOTOS'), findsOneWidget);
      expect(find.text('R\$ 71,70 por mês'), findsOneWidget);
    });

    testWidgets('"Desmarcar assinatura anual" removes the yearly one', (tester) async {
      cardsAndSubscriptions();
      bff.json('DELETE', '/api/subscriptions/annual/a-1', null, status: 204);
      await openApp(tester, size: const Size(1280, 1400));
      await tester.tap(find.byTooltip('Cartões'));
      await tester.pumpAndSettle();

      await tester.tap(find.descendant(of: find.widgetWithText(ListTile, 'CLUBE ANUAL'), matching: find.byType(PopupMenuButton<void>)));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Desmarcar assinatura anual'));
      await tester.pumpAndSettle();

      expect(bff.calls('DELETE', '/api/subscriptions/annual/a-1'), hasLength(1));
    });

    testWidgets('a subscription the server no longer has says so in Portuguese', (tester) async {
      cardsAndSubscriptions();
      bff.error('POST', '/api/subscriptions/hidden/m-3', 404, 'subscriptions.monthly_not_found');
      await openApp(tester, size: const Size(1280, 1400));
      await tester.tap(find.byTooltip('Cartões'));
      await tester.pumpAndSettle();

      await tester.tap(find.descendant(of: find.widgetWithText(ListTile, 'NUVEM FOTOS'), matching: find.byType(PopupMenuButton<void>)));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Não é assinatura'));
      await tester.pumpAndSettle();

      expect(find.text('Essa assinatura não existe mais. Atualize a tela.'), findsOneWidget);
      expect(find.text('NUVEM FOTOS'), findsOneWidget);
    });

    testWidgets('a failure only blanks the panel: the cards stay, and the panel retries', (tester) async {
      cardsAndSubscriptions();
      bff.error('GET', '/api/subscriptions', 503, 'bff.core_unavailable');
      await openApp(tester, size: const Size(1280, 900));
      await tester.tap(find.byTooltip('Cartões'));
      await tester.pumpAndSettle();

      expect(find.text('Vencimento'), findsWidgets);
      expect(find.text('Cartão Demo •••• 5162'), findsWidgets);
      expect(find.text('O serviço está fora do ar agora. Tente em alguns minutos.'), findsOneWidget);

      bff.json('GET', '/api/subscriptions', Fixtures.subscriptions());
      await tester.tap(find.text('Tentar de novo'));
      await tester.pumpAndSettle();

      expect(find.text('R\$ 71,70 por mês'), findsOneWidget);
    });
  });

  group('overview', () {
    testWidgets('the card shows the total, the count and the next yearly one, and leads to the cards', (tester) async {
      cardsAndSubscriptions();
      await openApp(tester);

      await tester.scrollUntilVisible(find.text('Ver em Cartões'), 300);
      expect(find.text('R\$ 71,70 por mês'), findsOneWidget);
      expect(find.text('3 assinaturas'), findsOneWidget);
      expect(find.text('Próxima anual: CLUBE ANUAL em 10/03/2027'), findsOneWidget);

      await tester.ensureVisible(find.text('Ver em Cartões'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Ver em Cartões'));
      await tester.pumpAndSettle();

      // The cards screen: its panel with the yearly plans, and the cards under it.
      await tester.scrollUntilVisible(find.text('Anuais'), 300, scrollable: screenList);
      expect(find.text('Anuais'), findsOneWidget);
      await tester.scrollUntilVisible(find.text('Vencimento').first, 300, scrollable: screenList);
      expect(find.text('Vencimento'), findsWidgets);
    });

    testWidgets('without a yearly one the card says nothing of it', (tester) async {
      cardsAndSubscriptions(subscriptions: Fixtures.subscriptions(annual: [], annualTotal: '0.00'));
      await openApp(tester);

      await tester.scrollUntilVisible(find.text('Ver em Cartões'), 300);
      expect(find.text('R\$ 71,70 por mês'), findsOneWidget);
      expect(find.textContaining('Próxima anual'), findsNothing);
    });

    testWidgets('a failure stays in the card: the rest of the overview shows', (tester) async {
      cardsAndSubscriptions();
      bff.error('GET', '/api/subscriptions', 503, 'bff.core_unavailable');
      await openApp(tester);

      expect(find.text('R\$ 23.456,78'), findsOneWidget);
      await tester.scrollUntilVisible(find.text('Ver em Cartões'), 300);
      expect(find.text('Assinaturas'), findsOneWidget);
      expect(find.text('Esta parte não carregou agora. Puxe para atualizar.'), findsWidgets);
      await tester.scrollUntilVisible(find.text('SUPERMERCADO BOM PRECO'), 300);
      expect(find.text('SUPERMERCADO BOM PRECO'), findsOneWidget);
    });
  });

  group('statement', () {
    const purchase = 'tx-card';

    Future<SubscriptionsController> openStatement(WidgetTester tester, {List<Map<String, Object?>>? annual}) async {
      bff.json('GET', '/api/accounts', [Fixtures.account(), Fixtures.cardAccount()]);
      bff.json('GET', '/api/subscriptions', Fixtures.subscriptions(monthly: [], annual: annual ?? [], monthlyTotal: '0.00'));
      bff.json('GET', '/api/transactions', Fixtures.page([
        Fixtures.transaction(id: purchase, description: 'NUVEM FOTOS ANUAL', amount: '120.00', accountId: Fixtures.cardId),
        Fixtures.transaction(
            id: 'tx-installment', description: 'NOTEBOOK', amount: '389.90', accountId: Fixtures.cardId, installmentNumber: 3, installmentTotal: 10),
        Fixtures.transaction(id: 'tx-single', description: 'COMPRA A VISTA 1X', amount: '80.00', accountId: Fixtures.cardId, installmentNumber: 1, installmentTotal: 1),
        Fixtures.transaction(id: 'tx-refund', description: 'ESTORNO LOJA', amount: '30.00', direction: 'INFLOW', accountId: Fixtures.cardId),
        Fixtures.transaction(id: 'tx-debit', description: 'MERCADO', amount: '45.90'),
      ]));
      tester.view.physicalSize = const Size(800, 1400);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      final subscriptions = SubscriptionsController(SubscriptionsApi(fakeClient(bff)))..load();
      final controller = TransactionsController(TransactionsApi(fakeClient(bff)),
          dataChanges: DataChanges(), today: DateTime(2026, 10, 2));
      await tester.pumpWidget(MaterialApp(
        theme: AppTheme.dark(),
        locale: const Locale('pt', 'BR'),
        supportedLocales: AppLocalizations.supportedLocales,
        localizationsDelegates: const [AppLocalizations.delegate, ...GlobalMaterialLocalizations.delegates],
        home: MultiProvider(
          providers: [
            ChangeNotifierProvider.value(value: controller..start()),
            ChangeNotifierProvider.value(value: subscriptions),
          ],
          child: const TransactionsScreen(),
        ),
      ));
      await tester.pumpAndSettle();
      return subscriptions;
    }

    testWidgets('the action only shows for a one-time purchase on a credit card', (tester) async {
      await openStatement(tester);

      for (final (description, offered) in const [
        ('NUVEM FOTOS ANUAL', true),
        ('COMPRA A VISTA 1X', true),
        ('NOTEBOOK', false),
        ('ESTORNO LOJA', false),
        ('MERCADO', false),
      ]) {
        await tester.tap(find.text(description));
        await tester.pumpAndSettle();
        expect(find.text('Marcar como assinatura anual'), offered ? findsOneWidget : findsNothing, reason: description);
        if (offered) {
          await tester.tapAt(const Offset(10, 10));
          await tester.pumpAndSettle();
        }
      }
    });

    testWidgets('marks it as a yearly plan, and the tile says so; marking again undoes it', (tester) async {
      var marked = false;
      bff.on('POST', '/api/subscriptions/annual', (_) async {
        marked = true;
        return FakeResponse(Fixtures.annualSubscription('a-7', purchase, 'NUVEM FOTOS ANUAL', '120.00'), status: 201);
      });
      bff.on('DELETE', '/api/subscriptions/annual/a-7', (_) async {
        marked = false;
        return const FakeResponse(null, status: 204);
      });
      await openStatement(tester);
      bff.on('GET', '/api/subscriptions', (_) async => FakeResponse(Fixtures.subscriptions(
          monthly: [],
          monthlyTotal: '0.00',
          annual: [if (marked) Fixtures.annualSubscription('a-7', purchase, 'NUVEM FOTOS ANUAL', '120.00')])));
      expect(find.textContaining(' · Assinatura anual'), findsNothing);

      await tester.tap(find.text('NUVEM FOTOS ANUAL'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Marcar como assinatura anual'));
      await tester.pumpAndSettle();

      expect(bff.calls('POST', '/api/subscriptions/annual').single.data, {'transactionId': purchase});
      expect(find.text('Marcada como assinatura anual'), findsOneWidget);
      expect(find.textContaining(' · Assinatura anual'), findsOneWidget);

      await tester.tap(find.text('NUVEM FOTOS ANUAL'));
      await tester.pumpAndSettle();
      expect(find.text('Marcar como assinatura anual'), findsNothing);
      await tester.tap(find.text('Desmarcar assinatura anual'));
      await tester.pumpAndSettle();

      expect(bff.calls('DELETE', '/api/subscriptions/annual/a-7'), hasLength(1));
      expect(find.text('Assinatura anual desmarcada'), findsOneWidget);
      expect(find.textContaining(' · Assinatura anual'), findsNothing);
    });

    testWidgets('a purchase that is not a card purchase is explained in Portuguese (422)', (tester) async {
      bff.error('POST', '/api/subscriptions/annual', 422, 'subscriptions.not_a_card_purchase');
      await openStatement(tester);

      await tester.tap(find.text('NUVEM FOTOS ANUAL'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Marcar como assinatura anual'));
      await tester.pumpAndSettle();

      expect(find.text('Só dá para marcar compras à vista no cartão de crédito.'), findsOneWidget);
      expect(find.text('Marcada como assinatura anual'), findsNothing);
    });

    testWidgets('a purchase the server does not find says so (404)', (tester) async {
      bff.error('POST', '/api/subscriptions/annual', 404, 'subscriptions.transaction_not_found');
      await openStatement(tester);

      await tester.tap(find.text('NUVEM FOTOS ANUAL'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Marcar como assinatura anual'));
      await tester.pumpAndSettle();

      expect(find.text('Essa compra não foi encontrada.'), findsOneWidget);
    });

    testWidgets('a purchase already marked offers to unmark it, and shows it in the tile', (tester) async {
      await openStatement(tester, annual: [Fixtures.annualSubscription('a-1', purchase, 'NUVEM FOTOS ANUAL', '120.00')]);

      expect(find.textContaining(' · Assinatura anual'), findsOneWidget);
      await tester.tap(find.text('NUVEM FOTOS ANUAL'));
      await tester.pumpAndSettle();

      expect(find.text('Desmarcar assinatura anual'), findsOneWidget);
      expect(find.text('Marcar como assinatura anual'), findsNothing);
    });
  });
}
