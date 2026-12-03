import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:wallet/app.dart';
import 'package:wallet/core/router/adaptive_shell.dart';

import '../support/fake_bff.dart';
import '../support/fixtures.dart';

void main() {
  setUpAll(setUpLocale);

  late FakeBff bff;

  setUp(() => bff = FakeBff());

  Future<void> openApp(WidgetTester tester, {Size size = const Size(400, 860), String? storedRefreshToken = 'refresh-1'}) async {
    tester.view.physicalSize = size;
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(WalletApp(dependencies: fakeDependencies(bff, storedRefreshToken: storedRefreshToken)));
    await tester.pumpAndSettle();
  }

  group('login', () {
    testWidgets('wrong password shows the core\'s reason in Portuguese', (tester) async {
      bff.error('POST', '/api/auth/login', 401, 'auth.invalid_credentials');
      await openApp(tester, storedRefreshToken: null);

      await tester.enterText(find.widgetWithText(TextFormField, 'E-mail'), 'ana@example.com');
      await tester.enterText(find.widgetWithText(TextFormField, 'Senha'), 'errada123');
      await tester.tap(find.widgetWithText(FilledButton, 'Entrar'));
      await tester.pumpAndSettle();

      expect(find.text('E-mail ou senha incorretos. Se você acabou de criar a conta, abra antes o link que enviamos para o seu e-mail.'),
          findsOneWidget);
      expect(bff.calls('POST', '/api/auth/login').single.data, {'email': 'ana@example.com', 'password': 'errada123'});
    });

    testWidgets('a good login lands on the overview', (tester) async {
      bff.signedIn();
      bff.json('POST', '/api/auth/login', {
        'accessToken': 'access-1',
        'tokenType': 'Bearer',
        'expiresIn': 900,
        'refreshToken': 'refresh-1',
        'refreshTokenExpiresAt': '2026-11-01T12:00:00Z',
      });
      bff.json('GET', '/api/home', Fixtures.home());
      await openApp(tester, storedRefreshToken: null);

      await tester.enterText(find.widgetWithText(TextFormField, 'E-mail'), 'ana@example.com');
      await tester.enterText(find.widgetWithText(TextFormField, 'Senha'), 'certa1234');
      await tester.tap(find.widgetWithText(FilledButton, 'Entrar'));
      await tester.pumpAndSettle();

      expect(find.text('Olá, Ana!'), findsOneWidget);
    });
  });

  testWidgets('signing out on purpose and back in starts at the overview, not where the user left', (tester) async {
    bff.signedIn();
    bff.json('GET', '/api/home', Fixtures.home());
    bff.json('POST', '/api/auth/logout', null, status: 204);
    bff.json('POST', '/api/auth/login', {
      'accessToken': 'access-9',
      'tokenType': 'Bearer',
      'expiresIn': 900,
      'refreshToken': 'refresh-9',
      'refreshTokenExpiresAt': '2026-11-01T12:00:00Z',
    });
    await openApp(tester);

    await tester.tap(find.text('Mais'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Ajustes'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Sair'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Sair'));
    await tester.pumpAndSettle();
    expect(find.widgetWithText(FilledButton, 'Entrar'), findsOneWidget);

    await tester.enterText(find.widgetWithText(TextFormField, 'E-mail'), 'ana@example.com');
    await tester.enterText(find.widgetWithText(TextFormField, 'Senha'), 'certa1234');
    await tester.tap(find.widgetWithText(FilledButton, 'Entrar'));
    await tester.pumpAndSettle();

    expect(find.text('Olá, Ana!'), findsOneWidget);
  });

  group('overview', () {
    testWidgets('shows net worth, accounts, cards and recent movements from one call', (tester) async {
      bff.signedIn();
      bff.json('GET', '/api/home', Fixtures.home());
      await openApp(tester);

      expect(find.text('R\$ 23.456,78'), findsOneWidget);
      expect(find.text('Banco Demo'), findsOneWidget);
      expect(find.text('Conta Corrente •••• 4567'), findsOneWidget);
      await tester.scrollUntilVisible(find.text('SUPERMERCADO BOM PRECO'), 300);
      expect(find.text('+R\$ 7.350,00'), findsWidgets);
      expect(find.text('-R\$ 210,45'), findsOneWidget);
      expect(bff.calls('GET', '/api/home'), hasLength(1));
    });

    testWidgets('a part that failed on the server only blanks its own block', (tester) async {
      bff.signedIn();
      bff.json('GET', '/api/home', Fixtures.home(unavailable: ['creditCards']));
      bff.json('GET', '/api/planning', Fixtures.plan());
      bff.json('GET', '/api/subscriptions', Fixtures.subscriptions());
      await openApp(tester);

      expect(find.text('R\$ 23.456,78'), findsOneWidget);
      await tester.scrollUntilVisible(find.text('Esta parte não carregou agora. Puxe para atualizar.'), 300);
      expect(find.text('Esta parte não carregou agora. Puxe para atualizar.'), findsOneWidget);
    });

    testWidgets('"Sobra do mês" shows what is left of the salary and opens the planning', (tester) async {
      bff.signedIn();
      bff.json('GET', '/api/home', Fixtures.home());
      bff.json('GET', '/api/planning', Fixtures.plan(
        salary: Fixtures.planSalary(date: '2026-10-05', predicted: true, source: 'PREVIOUS_MONTH'),
      ));
      await openApp(tester);

      await tester.ensureVisible(find.text('Ver planejamento'));
      await tester.pumpAndSettle();
      expect(find.text('Sobra do mês'), findsOneWidget);
      expect(find.text('R\$ 707,60'), findsOneWidget);
      // Each slice of the bar is named with a dot of its color, as in the planning (R$ and the
      // amount are joined by a no-break space, as the money format writes them).
      for (final item in ['Banco Demo R\$\u00a0512,40', 'Nubank R\$\u00a0230,00', 'Gastos fixos R\$\u00a01.650,00',
        'Sobra R\$\u00a0707,60']) {
        expect(find.text(item), findsOneWidget);
      }
      // The card of Fixtures.home uses R\$ 1.243,22 of R\$ 12.000,00.
      await tester.scrollUntilVisible(find.text('10% usado'), 300);
      expect(find.text('10% usado'), findsOneWidget);
      expect(find.text('Com o salário previsto.'), findsOneWidget);

      await tester.tap(find.text('Ver planejamento'));
      await tester.pumpAndSettle();
      expect(find.text('Planejamento'), findsWidgets);
      expect(find.text('Salário líquido'), findsOneWidget);
    });

    testWidgets('a broker with only investments stays out of the accounts block', (tester) async {
      bff.signedIn();
      final home = Fixtures.home();
      (home['institutions'] as List).add({
        'connectionId': '6f1c2a9e-0000-4000-8000-0000000000ff',
        'institutionName': 'Corretora Demo',
        'institutionImageUrl': null,
        'status': 'ACTIVE',
        'lastSyncedAt': '2026-10-02T09:00:00Z',
        'accounts': <Object>[],
      });
      bff.json('GET', '/api/home', home);
      await openApp(tester);

      expect(find.text('Banco Demo'), findsOneWidget);
      expect(find.text('Corretora Demo'), findsNothing);
    });

    testWidgets('with nothing linked it points to the connections screen', (tester) async {
      bff.signedIn();
      bff.json('GET', '/api/home', {
        'overview': Fixtures.home()['overview'],
        'institutions': <Object>[],
        'creditCards': <Object>[],
        'recentTransactions': <Object>[],
        'unavailable': <Object>[],
      });
      bff.json('GET', '/api/connections', <Object>[]);
      await openApp(tester);

      await tester.tap(find.text('Conectar banco'));
      await tester.pumpAndSettle();

      // Tests run as Android, where the bank is connected through Pluggy Connect.
      expect(find.widgetWithText(FloatingActionButton, 'Conectar banco'), findsOneWidget);
    });
  });

  group('adaptive shell', () {
    testWidgets('bottom bar on a phone, the round-button rail from a tablet up', (tester) async {
      bff.signedIn();
      bff.json('GET', '/api/home', Fixtures.home());
      bff.json('GET', '/api/cards', [Fixtures.card()]);

      await openApp(tester, size: const Size(400, 860));
      expect(find.byType(NavigationBar), findsOneWidget);
      expect(find.text('Mais'), findsOneWidget);
      expect(find.byType(WalletRail), findsNothing);

      for (final size in const [Size(700, 900), Size(1280, 900)]) {
        tester.view.physicalSize = size;
        await tester.pumpAndSettle();
        expect(find.byType(WalletRail), findsOneWidget);
        expect(find.byType(NavigationBar), findsNothing);
      }

      await tester.tap(find.byTooltip('Cartões'));
      await tester.pumpAndSettle();
      expect(find.text('Cartão Demo •••• 5162'), findsOneWidget);
    });

    testWidgets('the sun in the dark theme switches to light, and back', (tester) async {
      bff.signedIn();
      bff.json('GET', '/api/home', Fixtures.home());
      await openApp(tester, size: const Size(1280, 900));
      expect(Theme.of(tester.element(find.byType(WalletRail))).brightness, Brightness.dark);

      await tester.tap(find.byTooltip('Tema claro'));
      await tester.pumpAndSettle();
      expect(Theme.of(tester.element(find.byType(WalletRail))).brightness, Brightness.light);

      await tester.tap(find.byTooltip('Tema escuro'));
      await tester.pumpAndSettle();
      expect(Theme.of(tester.element(find.byType(WalletRail))).brightness, Brightness.dark);
    });

    testWidgets('the planning is in the "Mais" of the phone and in the rail', (tester) async {
      bff.signedIn();
      bff.json('GET', '/api/home', Fixtures.home());
      bff.json('GET', '/api/planning', Fixtures.plan());
      await openApp(tester);

      await tester.tap(find.text('Mais'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Planejamento'));
      await tester.pumpAndSettle();
      expect(find.text('Salário líquido'), findsOneWidget);

      tester.view.physicalSize = const Size(1280, 900);
      await tester.pumpAndSettle();
      await tester.tap(find.byTooltip('Início'));
      await tester.pumpAndSettle();
      await tester.tap(find.byTooltip('Planejamento'));
      await tester.pumpAndSettle();
      expect(find.text('Salário líquido'), findsOneWidget);
    });

    testWidgets('"Mais" on a phone opens the other destinations', (tester) async {
      bff.signedIn();
      bff.json('GET', '/api/home', Fixtures.home());
      bff.json('GET', '/api/connections', [Fixtures.connection()]);
      await openApp(tester);

      await tester.tap(find.text('Mais'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Conexões'));
      await tester.pumpAndSettle();

      expect(find.text('Banco Demo'), findsOneWidget);
      expect(find.text('Ativa'), findsOneWidget);
    });
  });
}
