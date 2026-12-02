import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:wallet/core/api/api_client.dart';
import 'package:wallet/core/api/auth_interceptor.dart';
import 'package:wallet/core/session/session_api.dart';
import 'package:wallet/core/session/session_controller.dart';

import '../support/fake_bff.dart';

/// The personal mode on the app's side: the PC opens straight away, a device the PC has not paired is told so,
/// and the session is renewed by asking for the access token again, never with a refresh token.
void main() {
  late FakeBff bff;
  late ApiClient api;
  late MemorySessionStore store;
  late SessionController session;

  setUp(() {
    bff = FakeBff();
    api = fakeClient(bff);
    // A refresh token left by the ordinary mode, to prove the personal one throws it away.
    store = MemorySessionStore('refresh-1');
    session = SessionController(api: SessionApi(api), store: store);
    api.dio.interceptors.add(AuthInterceptor(session, api.dio));
  });

  group('restore', () {
    test('a 200 signs in with no login, as personal, and keeps no refresh token', () async {
      bff.personal();

      await session.restore();

      expect(session.status, SessionStatus.signedIn);
      expect(session.isPersonal, isTrue);
      expect(session.accessToken, 'access-personal');
      expect(session.user!.displayName, 'Rafael');
      expect(store.token, isNull, reason: 'the old one is erased and none is stored');
      expect(bff.calls('POST', '/api/auth/refresh'), isEmpty);
      expect(bff.calls('POST', '/api/auth/login'), isEmpty);
      expect(bff.calls('POST', '/api/auth/personal').single.headers[ApiClient.clientHeader], 'mobile');
    });

    test('404 auth.personal_mode_off goes on with the ordinary flow', () async {
      bff.error('POST', '/api/auth/personal', 404, 'auth.personal_mode_off');
      bff.signedIn();

      await session.restore();

      expect(session.status, SessionStatus.signedIn);
      expect(session.isPersonal, isFalse);
      expect(store.token, 'refresh-2');
      expect(bff.calls('POST', '/api/auth/refresh').single.data, {'refreshToken': 'refresh-1'});
    });

    test('the ordinary flow without a stored token is signed out', () async {
      bff.error('POST', '/api/auth/personal', 404, 'auth.personal_mode_off');
      store.token = null;

      await session.restore();

      expect(session.status, SessionStatus.signedOut);
      expect(session.isPersonal, isFalse);
    });

    test('a BFF that does not know the route at all is the same as the mode off', () async {
      bff.signedIn();

      await session.restore();

      expect(session.status, SessionStatus.signedIn);
      expect(session.isPersonal, isFalse);
    });

    test('403 auth.device_not_paired is the not paired status', () async {
      bff.error('POST', '/api/auth/personal', 403, 'auth.device_not_paired');

      await session.restore();

      expect(session.status, SessionStatus.notPaired);
      expect(session.isPersonal, isFalse);
      expect(session.accessToken, isNull);
      expect(store.token, 'refresh-1', reason: 'nothing was decided about the stored session');
      expect(bff.calls('POST', '/api/auth/refresh'), isEmpty);
    });

    for (final (status, code) in [
      (429, 'rate_limit.exceeded'),
      (500, 'internal.error'),
      (503, 'bff.core_unavailable'),
      (409, 'auth.personal_mode_ambiguous'),
      (403, 'network.not_local'),
    ]) {
      test('$status $code is unreachable, with the reason for the splash', () async {
        bff.error('POST', '/api/auth/personal', status, code);

        await session.restore();

        expect(session.status, SessionStatus.unreachable);
        expect(session.restoreError!.code, code);
        expect(bff.calls('POST', '/api/auth/refresh'), isEmpty);
      });
    }

    test('trying again after the PC paired the device signs in', () async {
      bff.error('POST', '/api/auth/personal', 403, 'auth.device_not_paired');
      await session.restore();
      expect(session.status, SessionStatus.notPaired);

      bff.personal();
      await session.restore();

      expect(session.status, SessionStatus.signedIn);
      expect(session.isPersonal, isTrue);
    });
  });

  group('renewing', () {
    test('asks for the personal session again, not the refresh', () async {
      bff.personal();
      await session.restore();
      bff.on('POST', '/api/auth/personal',
          (_) async => const FakeResponse({'accessToken': 'access-2', 'tokenType': 'Bearer', 'expiresIn': 900}));
      bff.on('GET', '/api/cards', (request) async => request.headers['Authorization'] == 'Bearer access-2'
          ? const FakeResponse(<Object>[])
          : const FakeResponse({'code': 'auth.unauthenticated', 'message': 'expired'}, status: 401));

      expect(await api.get('/api/cards'), isEmpty);

      expect(bff.calls('POST', '/api/auth/personal'), hasLength(2), reason: 'one at startup, one for the 401');
      expect(bff.calls('POST', '/api/auth/refresh'), isEmpty);
      expect(session.accessToken, 'access-2');
      expect(store.token, isNull);
    });

    test('two calls failing together renew once', () async {
      bff.personal();
      await session.restore();
      final renewals = <Completer<FakeResponse>>[];
      bff.on('POST', '/api/auth/personal', (_) {
        final completer = Completer<FakeResponse>();
        renewals.add(completer);
        return completer.future;
      });
      bff.on('GET', '/api/cards', (request) async => request.headers['Authorization'] == 'Bearer access-2'
          ? const FakeResponse(<Object>[])
          : const FakeResponse({'code': 'auth.unauthenticated', 'message': 'expired'}, status: 401));

      final first = api.get('/api/cards');
      final second = api.get('/api/cards');
      await pumpEventQueue();
      expect(renewals, hasLength(1));
      renewals.single.complete(const FakeResponse({'accessToken': 'access-2', 'tokenType': 'Bearer', 'expiresIn': 900}));

      expect(await first, isEmpty);
      expect(await second, isEmpty);
      expect(bff.calls('POST', '/api/auth/personal'), hasLength(2), reason: 'one at startup, one for both calls');
      expect(bff.calls('POST', '/api/auth/refresh'), isEmpty);
    });

    test('a renewal that fails for lack of service keeps the session', () async {
      bff.personal();
      await session.restore();
      bff.error('POST', '/api/auth/personal', 503, 'bff.core_unavailable');
      bff.error('GET', '/api/cards', 401, 'auth.unauthenticated');

      await expectLater(api.get('/api/cards'), throwsA(anything));

      expect(session.status, SessionStatus.signedIn);
      expect(session.isPersonal, isTrue);
    });

    test('a device the PC stopped letting in goes back to the not paired status', () async {
      bff.personal();
      await session.restore();
      bff.error('POST', '/api/auth/personal', 403, 'auth.device_not_paired');
      bff.error('GET', '/api/cards', 401, 'auth.unauthenticated');

      await expectLater(api.get('/api/cards'), throwsA(anything));

      expect(session.status, SessionStatus.notPaired);
      expect(session.accessToken, isNull);
      expect(session.isPersonal, isFalse);
    });

    test('a BFF that left the personal mode ends the session at the ordinary sign-in', () async {
      bff.personal();
      await session.restore();
      bff.error('POST', '/api/auth/personal', 404, 'auth.personal_mode_off');
      bff.error('GET', '/api/cards', 401, 'auth.unauthenticated');

      await expectLater(api.get('/api/cards'), throwsA(anything));

      expect(session.status, SessionStatus.signedOut);
      expect(session.lastSignOutReason, SignOutReason.expired);
      expect(session.isPersonal, isFalse);
    });
  });

  test('signing out in the personal mode asks the server for nothing', () async {
    bff.personal();
    await session.restore();

    await session.signOut();

    expect(session.status, SessionStatus.signedOut);
    expect(bff.calls('POST', '/api/auth/logout'), isEmpty);
  });
}
