import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences_platform_interface/in_memory_shared_preferences_async.dart';
import 'package:shared_preferences_platform_interface/shared_preferences_async_platform_interface.dart';
import 'package:wallet/app.dart';
import 'package:wallet/core/config/server_address.dart';

import '../support/fake_bff.dart';
import '../support/fixtures.dart';

/// The personal mode on the screens: the PC opens straight on the home, with nothing to sign in or accept;
/// a device the PC has not paired is told to open the Wallet there; and Settings keeps only what a lone owner needs.
void main() {
  setUpAll(setUpLocale);

  late FakeBff bff;

  setUp(() {
    SharedPreferencesAsyncPlatform.instance = InMemorySharedPreferencesAsync.empty();
    bff = FakeBff();
  });

  Future<void> open(WidgetTester tester, {ServerAddress? server, String? storedRefreshToken}) async {
    tester.view.physicalSize = const Size(400, 860);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(WalletApp(
      dependencies: AppDependencies.create(
        api: fakeClient(bff),
        store: MemorySessionStore(storedRefreshToken),
        server: server,
        withAppLock: false,
      ),
    ));
    await tester.pumpAndSettle();
  }

  group('opening', () {
    testWidgets('lands on the home with no login and without the terms notice', (tester) async {
      bff.personal();
      bff.json('GET', '/api/home', Fixtures.home());

      await open(tester);

      expect(find.text('Olá, Rafael!'), findsOneWidget);
      expect(find.text('Entrar'), findsNothing);
      expect(find.text('Atualizamos os Termos de Uso e a Política de Privacidade'), findsNothing);
      expect(bff.calls('POST', '/api/auth/login'), isEmpty);
      expect(bff.calls('POST', '/api/me/terms'), isEmpty);
    });

    testWidgets('a BFF off the personal mode shows the ordinary login', (tester) async {
      bff.error('POST', '/api/auth/personal', 404, 'auth.personal_mode_off');

      await open(tester);

      expect(find.widgetWithText(FilledButton, 'Entrar'), findsOneWidget);
      expect(find.text('Ainda não tenho conta'), findsOneWidget);
    });

    testWidgets('a BFF off the personal mode and a stored session still opens it', (tester) async {
      bff.error('POST', '/api/auth/personal', 404, 'auth.personal_mode_off');
      bff.signedIn();
      bff.json('GET', '/api/home', Fixtures.home());

      await open(tester, storedRefreshToken: 'refresh-1');

      expect(find.text('Olá, Rafael!'), findsOneWidget);
    });

    testWidgets('a database with the wrong number of accounts says so on the splash', (tester) async {
      bff.error('POST', '/api/auth/personal', 409, 'auth.personal_mode_ambiguous');

      await open(tester);

      expect(find.text('O modo pessoal precisa de exatamente uma conta no banco.'), findsOneWidget);
      expect(find.text('Tentar de novo'), findsOneWidget);
    });

    testWidgets('a device out of the network says the server is for the network only', (tester) async {
      bff.error('POST', '/api/auth/personal', 403, 'network.not_local');

      await open(tester);

      expect(find.text('Este servidor só atende aparelhos da sua rede.'), findsOneWidget);
    });

    testWidgets('a server reached by a name says to use the IP address or localhost', (tester) async {
      bff.error('POST', '/api/auth/personal', 403, 'network.host_not_allowed');

      await open(tester);

      expect(find.text('Use o endereço IP do PC ou localhost para falar com o Wallet.'), findsOneWidget);
    });

    testWidgets('an offline server keeps the usual splash text', (tester) async {
      bff.error('POST', '/api/auth/personal', 503, 'bff.core_unavailable');

      await open(tester);

      expect(find.text('Não foi possível falar com o servidor do Wallet. Confira sua conexão.'), findsOneWidget);
    });
  });

  group('a device the PC has not paired', () {
    setUp(() => bff.error('POST', '/api/auth/personal', 403, 'auth.device_not_paired'));

    testWidgets('gets the not paired screen, not the login', (tester) async {
      await open(tester);

      expect(find.text('Este aparelho ainda não tem acesso'), findsOneWidget);
      expect(find.text('Abra o Wallet no PC para liberar este aparelho.'), findsOneWidget);
      expect(find.widgetWithText(FilledButton, 'Tentar de novo'), findsOneWidget);
      expect(find.text('Entrar'), findsNothing);
    });

    testWidgets('shows the same server editor as the login, and the address can be changed', (tester) async {
      final server = await ServerAddress.load();

      await open(tester, server: server);

      expect(find.textContaining('Servidor: '), findsOneWidget);
      await tester.tap(find.text('Alterar'));
      await tester.pumpAndSettle();
      expect(find.text('Endereço do servidor'), findsOneWidget);
      await tester.enterText(find.byType(TextField), '192.168.0.10');
      await tester.tap(find.widgetWithText(FilledButton, 'Salvar'));
      await tester.pumpAndSettle();

      expect(server.current, 'http://192.168.0.10:8080');
      expect(find.text('Servidor: 192.168.0.10:8080'), findsOneWidget);
    });

    testWidgets('"Tentar de novo" asks again and, once the PC allowed it, opens the home', (tester) async {
      bff.json('GET', '/api/home', Fixtures.home());
      await open(tester);
      expect(bff.calls('POST', '/api/auth/personal'), hasLength(1));

      bff.personal();
      await tester.tap(find.widgetWithText(FilledButton, 'Tentar de novo'));
      await tester.pumpAndSettle();

      expect(bff.calls('POST', '/api/auth/personal'), hasLength(2));
      expect(find.text('Olá, Rafael!'), findsOneWidget);
      expect(find.text('Este aparelho ainda não tem acesso'), findsNothing);
    });

    testWidgets('"Tentar de novo" while still not paired stays on the screen', (tester) async {
      await open(tester);

      await tester.tap(find.widgetWithText(FilledButton, 'Tentar de novo'));
      await tester.pumpAndSettle();

      expect(bff.calls('POST', '/api/auth/personal'), hasLength(2));
      expect(find.text('Este aparelho ainda não tem acesso'), findsOneWidget);
    });
  });

  group('Settings', () {
    Future<void> openSettings(WidgetTester tester) async {
      await tester.tap(find.text('Mais'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Ajustes'));
      await tester.pumpAndSettle();
    }

    testWidgets('keep the name, the appearance and "Seus dados", and hide what needs a password or a sign-in',
        (tester) async {
      bff.personal();
      bff.json('GET', '/api/home', Fixtures.home());
      await open(tester);

      await openSettings(tester);

      expect(find.text('Rafael'), findsWidgets);
      expect(find.text('Alterar o nome'), findsOneWidget);
      expect(find.text('Aparência'), findsOneWidget);
      await tester.scrollUntilVisible(find.text('Seus dados'), 200);
      expect(find.text('Seus dados'), findsOneWidget);

      for (final hidden in [
        'Trocar o e-mail',
        'dono@wallet.local',
        'Trocar senha',
        'Verificação em duas etapas',
        'Novos códigos de recuperação',
        'Sessão no navegador',
        'Sair',
        'Zona de perigo',
        'Excluir conta',
      ]) {
        expect(find.text(hidden), findsNothing, reason: hidden);
      }
    });

    testWidgets('the ordinary mode still has all of them', (tester) async {
      bff.error('POST', '/api/auth/personal', 404, 'auth.personal_mode_off');
      bff.signedIn();
      bff.json('GET', '/api/home', Fixtures.home());
      await open(tester, storedRefreshToken: 'refresh-1');

      await openSettings(tester);

      expect(find.text('rafael@example.com'), findsOneWidget);
      expect(find.text('Trocar senha'), findsOneWidget);
      expect(find.text('Verificação em duas etapas'), findsOneWidget);
      expect(find.text('Sair'), findsOneWidget);
      await tester.scrollUntilVisible(find.text('Excluir conta'), 200);
      expect(find.text('Excluir conta'), findsOneWidget);
    });
  });
}
