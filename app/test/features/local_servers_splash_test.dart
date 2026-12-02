import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';
import 'package:wallet/core/desktop/server_host.dart';
import 'package:wallet/core/l10n/app_localizations.dart';
import 'package:wallet/core/session/session_api.dart';
import 'package:wallet/core/session/session_controller.dart';
import 'package:wallet/features/auth/presentation/splash_screen.dart';

import '../support/fake_bff.dart';

class _Servers extends ServerHost {
  ServerHostStatus _status = ServerHostStatus.idle;
  Completer<bool> running = Completer<bool>();

  @override
  ServerHostStatus get status => _status;

  set status(ServerHostStatus status) {
    _status = status;
    notifyListeners();
  }

  @override
  Future<bool> ensureRunning() {
    status = const ServerHostStatus(ServerHostPhase.starting);
    return running.future;
  }

  @override
  Future<void> stop() async {}
}

void main() {
  setUpAll(setUpLocale);

  late FakeBff bff;
  late _Servers servers;
  late SessionController session;

  /// Built inside each test, in its fake clock: a client made outside it would wait on real timers.
  void build() {
    bff = FakeBff()..signedIn();
    servers = _Servers();
    session = SessionController(
      api: SessionApi(fakeClient(bff)),
      store: MemorySessionStore('refresh-1'),
      beforeRestore: servers.ensureRunning,
    );
  }

  /// The spinner never settles, so pumpAndSettle would wait forever: a few frames let the fake BFF
  /// answer and the splash draw the result.
  Future<void> settle(WidgetTester tester) async {
    for (var frame = 0; frame < 10; frame++) {
      await tester.pump(const Duration(milliseconds: 100));
    }
  }

  Future<void> show(WidgetTester tester) {
    build();
    return tester.pumpWidget(MultiProvider(
        providers: [
          ChangeNotifierProvider.value(value: session),
          ChangeNotifierProvider<ServerHost?>.value(value: servers),
        ],
        child: const MaterialApp(
          locale: Locale('pt', 'BR'),
          supportedLocales: AppLocalizations.supportedLocales,
          localizationsDelegates: [AppLocalizations.delegate, ...GlobalMaterialLocalizations.delegates],
          home: SplashScreen(),
        ),
      ));
  }

  testWidgets('the session waits for the servers, and the splash says they are starting', (tester) async {
    await show(tester);

    unawaited(session.restore());
    await tester.pump();

    expect(find.text('Iniciando o Wallet…'), findsOneWidget);
    expect(bff.requests, isEmpty, reason: 'nothing is asked before the servers answer');

    servers
      ..status = const ServerHostStatus(ServerHostPhase.ready)
      ..running.complete(true);
    await settle(tester);

    expect(session.status, SessionStatus.signedIn);
  });

  testWidgets('a server that stopped while starting is named, with where its log is', (tester) async {
    await show(tester);
    bff.error('POST', '/api/auth/refresh', 503, 'bff.core_unavailable');

    unawaited(session.restore());
    await tester.pump();
    servers
      ..status = const ServerHostStatus(ServerHostPhase.failed,
          problem: ServerProblem.exited, server: LocalServer.core, exitCode: 1, logs: r'C:\Users\ana\AppData\Local\Wallet\logs')
      ..running.complete(false);
    await settle(tester);

    expect(session.status, SessionStatus.unreachable);
    expect(find.textContaining('O core do Wallet parou ao iniciar'), findsOneWidget);
    expect(find.textContaining(r'AppData\Local\Wallet\logs'), findsOneWidget);
    expect(find.text('Tentar de novo'), findsOneWidget);
  });

  testWidgets('without the data key the splash says what to set', (tester) async {
    await show(tester);
    bff.error('POST', '/api/auth/refresh', 503, 'bff.core_unavailable');

    unawaited(session.restore());
    await tester.pump();
    servers
      ..status = const ServerHostStatus(ServerHostPhase.failed, problem: ServerProblem.missingDataKey, server: LocalServer.core)
      ..running.complete(false);
    await settle(tester);

    expect(find.textContaining('WALLET_DATA_KEY'), findsOneWidget);
  });
}
