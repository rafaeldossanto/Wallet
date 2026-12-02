import 'package:flutter/foundation.dart';

import '../api/api_exception.dart';
import 'session_api.dart';
import 'session_store.dart';

enum SessionStatus {
  /// Opening the app: checking whether a session is still valid.
  restoring,

  /// The check could not reach the BFF; a stored session may still be fine.
  unreachable,

  /// Personal mode, and the BFF knows this device is on the network but has not paired it: nobody signs in
  /// without a password here, so the app asks to open the Wallet on the PC to allow it.
  notPaired,
  signedOut,
  signedIn,
}

enum SignOutReason { requested, expired, idle, accountDeleted, passwordChanged }

/// The signed-in user and the access token, in memory only.
class SessionController extends ChangeNotifier {
  SessionController({required this._api, required this._store, this._beforeRestore});

  final SessionApi _api;
  final SessionStore _store;

  /// The Windows app's servers: brought up (or checked) before every [restore], the splash's
  /// "Tentar de novo" included, while the status stays [SessionStatus.restoring].
  final Future<void> Function()? _beforeRestore;

  SessionStatus _status = SessionStatus.restoring;
  String? _accessToken;
  UserProfile? _user;
  SignOutReason? _lastSignOutReason;
  Future<bool>? _renewing;

  /// Personal mode: the BFF signed this device in as the owner, with no password and no refresh token.
  /// A new access token comes from the same call, not from `/refresh`.
  bool _isPersonal = false;

  /// Why the last check came out [SessionStatus.unreachable], for the splash to say when it is more than "offline".
  ApiException? _restoreError;

  /// A deletion went out and no answer said how it ended (offline, timeout, a 5xx).
  bool _deletionUnconfirmed = false;

  SessionStatus get status => _status;

  bool get isSignedIn => _status == SessionStatus.signedIn;

  String? get accessToken => _accessToken;

  UserProfile? get user => _user;

  bool get isPersonal => _isPersonal;

  ApiException? get restoreError => _restoreError;

  /// Why the last session ended, so the login screen can say it (expired, idle).
  SignOutReason? get lastSignOutReason => _lastSignOutReason;

  /// Opening the app: first asks for the personal mode's session (the PC opens straight away, a paired
  /// device too); when the BFF says that mode is off, trades the stored refresh token (or the web cookie)
  /// for a new session.
  Future<void> restore() async {
    _status = SessionStatus.restoring;
    _restoreError = null;
    notifyListeners();
    await _beforeRestore?.call();
    try {
      final tokens = await _api.personal();
      // No refresh token in this mode, and none from an earlier one is worth keeping.
      await _store.clear();
      _isPersonal = true;
      await _start(tokens);
      return;
    } on ApiException catch (error) {
      if (error.code == 'auth.device_not_paired') {
        _isPersonal = false;
        _setStatus(SessionStatus.notPaired);
        return;
      }
      // A route that is not there (404) is a BFF that is off the mode, or older than it.
      if (error.status != 404) {
        _restoreError = error;
        _setStatus(SessionStatus.unreachable);
        return;
      }
    }
    _isPersonal = false;
    final stored = await _store.readRefreshToken();
    if (!kIsWeb && stored == null) {
      _setStatus(SessionStatus.signedOut);
      return;
    }
    try {
      await _start(await _api.refresh(stored));
    } on ApiException catch (error) {
      if (error.isUnauthorized) {
        await _store.clear();
        _setStatus(SessionStatus.signedOut);
      } else {
        // Offline, rate limited or the BFF is down: the stored session may still be good.
        _restoreError = error;
        _setStatus(SessionStatus.unreachable);
      }
    }
  }

  /// [code] once the core answered `auth.two_factor_required`: the authenticator's, or a recovery code.
  Future<void> signIn(String email, String password, {String? code}) async {
    await _start(await _api.login(email.trim(), password, code: code));
  }

  /// Does not sign in: the account waits for the link sent to [email], and the answer is the same
  /// whether or not the e-mail already had an account.
  Future<void> register({required String displayName, required String email, required String password}) =>
      _api.register(displayName: displayName.trim(), email: email.trim(), password: password);

  /// The user accepts the texts the profile brought (L15). When they changed meanwhile the server answers
  /// `legal.terms_outdated`: the profile is reloaded, which asks again with the new version, and the error goes on.
  Future<void> acceptTerms() async {
    final version = _user?.termsVersion;
    if (version == null) {
      return;
    }
    try {
      await _api.acceptTerms(version);
    } on ApiException catch (error) {
      if (error.code == 'legal.terms_outdated') {
        await _reloadUser();
      }
      rethrow;
    }
    await _reloadUser();
  }

  Future<void> resendConfirmation(String email) => _api.resendConfirmation(email.trim());

  /// The same answer for every e-mail; the link goes only to a confirmed account.
  Future<void> forgotPassword(String email) => _api.forgotPassword(email.trim());

  /// The core ends every session of the account with the change, this one included, so there is
  /// nothing to log out of: the session ends here too and the sign-in says why. A refusal
  /// ([ApiException]: wrong password, locked, offline) leaves the session as it was.
  Future<void> changePassword(String currentPassword, String newPassword) async {
    await _api.changePassword(currentPassword, newPassword);
    await _end(SignOutReason.passwordChanged);
  }

  Future<void> rename(String displayName) async {
    _setUser(await _api.rename(displayName.trim()));
  }

  /// The account moves once the link sent to [newEmail] is opened; until then [UserProfile.pendingEmail].
  Future<void> changeEmail(String newEmail, String password) async {
    await _api.changeEmail(newEmail.trim(), password);
    await _reloadUser();
  }

  Future<TwoFactorSetup> setUpTwoFactor(String password) => _api.setUpTwoFactor(password);

  /// Returns the recovery codes, which only this answer carries.
  Future<List<String>> enableTwoFactor(String code) async {
    final recoveryCodes = await _api.enableTwoFactor(code.trim());
    await _reloadUser();
    return recoveryCodes;
  }

  /// Returns the ten new recovery codes, which only this answer carries; the old ones stop working.
  Future<List<String>> renewRecoveryCodes(String password, String code) =>
      _api.renewRecoveryCodes(password, code.trim());

  Future<void> disableTwoFactor(String password, String code) async {
    await _api.disableTwoFactor(password, code.trim());
    await _reloadUser();
  }

  /// After a 401: renews the session unless another call already did it since [sentAuthorization]
  /// went out, in which case the caller only needs to repeat its request.
  Future<bool> renewAfter(String? sentAuthorization) {
    if (_accessToken != null && sentAuthorization != 'Bearer $_accessToken') {
      return Future.value(true);
    }
    return renew();
  }

  /// One renewal at a time. Two screens failing together must share it: the core rotates the
  /// refresh token on every use and reads a second use of the old one as theft.
  Future<bool> renew() => _renewing ??= _renew().whenComplete(() => _renewing = null);

  Future<bool> _renew() async {
    try {
      if (_isPersonal) {
        _accessToken = (await _api.personal()).accessToken;
        return true;
      }
      final tokens = await _api.refresh(await _store.readRefreshToken());
      _accessToken = tokens.accessToken;
      if (tokens.refreshToken != null) {
        await _store.saveRefreshToken(tokens.refreshToken!);
      }
      return true;
    } on ApiException catch (error) {
      if (_isPersonal && error.code == 'auth.device_not_paired') {
        // The PC no longer lets this device in: back to the screen that says so.
        _dropSession();
        _setStatus(SessionStatus.notPaired);
      } else if (_isPersonal && error.status == 404) {
        // The BFF was restarted out of the personal mode: the session is the ordinary one's to start.
        await _end(SignOutReason.expired);
      } else if (error.isUnauthorized) {
        // After a deletion nobody confirmed, a refused renewal is the account gone with its tokens.
        await _end(_deletionUnconfirmed ? SignOutReason.accountDeleted : SignOutReason.expired);
      }
      return false;
    }
  }

  Future<void> signOut({SignOutReason reason = SignOutReason.requested}) async {
    if (!_isPersonal) {
      try {
        await _api.logout(await _store.readRefreshToken());
      } on ApiException {
        // The session ends on this device anyway; the core expires the token on its own.
      }
    }
    await _end(reason);
  }

  /// Deletes the account for good (the core asks for [password] again) and ends the session on this
  /// device. A refusal ([ApiException]: wrong password, locked, offline) leaves the session as it
  /// was and reaches the caller, which says why.
  ///
  /// No answer, or a 5xx, does not say whether the core finished. If it did, the refresh token went
  /// with the account and the next renewal fails: that end is told as the deletion, not as an
  /// expired session.
  Future<void> deleteAccount(String password) async {
    try {
      await _api.deleteAccount(password);
    } on ApiException catch (error) {
      final status = error.status;
      _deletionUnconfirmed = status == null || status >= 500;
      rethrow;
    }
    await _end(SignOutReason.accountDeleted);
  }

  Future<void> _start(SessionTokens tokens) async {
    _accessToken = tokens.accessToken;
    if (tokens.refreshToken != null) {
      await _store.saveRefreshToken(tokens.refreshToken!);
    }
    try {
      _user = await _api.me();
    } on ApiException {
      _user = null;
    }
    _lastSignOutReason = null;
    _deletionUnconfirmed = false;
    _setStatus(SessionStatus.signedIn);
  }

  Future<void> _reloadUser() async {
    try {
      _setUser(await _api.me());
    } on ApiException {
      // The change went through; the profile shows it on the next load.
    }
  }

  void _setUser(UserProfile user) {
    _user = user;
    notifyListeners();
  }

  void _dropSession() {
    _accessToken = null;
    _user = null;
    _isPersonal = false;
  }

  Future<void> _end(SignOutReason reason) async {
    _dropSession();
    await _store.clear();
    _lastSignOutReason = reason;
    _deletionUnconfirmed = false;
    _setStatus(SessionStatus.signedOut);
  }

  void _setStatus(SessionStatus status) {
    _status = status;
    notifyListeners();
  }
}
