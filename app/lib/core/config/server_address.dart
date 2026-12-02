import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'app_config.dart';

/// Where the app finds the BFF. A build points at one ([AppConfig.bffUrl]); a phone that talks to
/// the BFF running on the user's PC gets the PC's address typed once on the login screen, and it
/// is remembered. Not in the browser, which always uses the build's.
class ServerAddress extends ChangeNotifier {
  ServerAddress._(this._preferences, this._saved);

  static const _key = 'wallet.server_url';

  /// The BFF's port when the address is typed without one.
  static const defaultPort = 8080;

  static Future<ServerAddress> load([SharedPreferencesAsync? preferences]) async {
    final store = preferences ?? SharedPreferencesAsync();
    return ServerAddress._(store, await store.getString(_key));
  }

  final SharedPreferencesAsync _preferences;
  String? _saved;

  String get current => _saved ?? AppConfig.bffUrl;

  bool get isCustom => _saved != null;

  /// The PC at home: `192.168.0.10`, `192.168.0.10:8080` or `http://...` → `http://192.168.0.10:8080`.
  /// The server on the internet, typed by its name (`app.example.com`) → `https://app.example.com`.
  /// Null when it is not an address.
  static String? normalize(String typed) {
    var text = typed.trim();
    if (text.isEmpty) {
      return null;
    }
    final schemeTyped = text.contains('://');
    if (!schemeTyped) {
      text = 'http://$text';
    }
    final uri = Uri.tryParse(text);
    if (uri == null || uri.host.isEmpty || !{'http', 'https'}.contains(uri.scheme) || uri.hasQuery) {
      return null;
    }
    if (!schemeTyped && !uri.hasPort && !_isLocalHost(uri.host)) {
      // A name on the internet is the server, which only answers https on its own port.
      return Uri(scheme: 'https', host: uri.host).toString();
    }
    final port = uri.hasPort ? uri.port : (schemeTyped ? null : defaultPort);
    return Uri(scheme: uri.scheme, host: uri.host, port: port).toString();
  }

  /// True when [address] is this machine itself: the Windows app then starts the servers it carries.
  static bool isThisMachine(String address) {
    final host = Uri.tryParse(address)?.host ?? '';
    return host == 'localhost' || host == '127.0.0.1' || host == '::1';
  }

  /// An IP address, `localhost` or a `.local` name: the PC at home, not the server on the internet.
  static bool _isLocalHost(String host) =>
      host == 'localhost' || host.endsWith('.local') || _ipv4.hasMatch(host) || host.contains(':');

  static final _ipv4 = RegExp(r'^\d{1,3}(\.\d{1,3}){3}$');

  /// False, and nothing saved, when [typed] is not an address.
  Future<bool> set(String typed) async {
    final address = normalize(typed);
    if (address == null) {
      return false;
    }
    _saved = address;
    notifyListeners();
    await _preferences.setString(_key, address);
    return true;
  }

  /// Back to the build's address.
  Future<void> reset() async {
    _saved = null;
    notifyListeners();
    await _preferences.remove(_key);
  }
}
