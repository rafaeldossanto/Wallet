import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:intl/intl.dart';

import 'app.dart';
import 'core/android/android.dart';
import 'core/config/server_address.dart';
import 'core/desktop/desktop.dart';
import 'core/format/dates.dart';
import 'core/theme/theme_controller.dart';

/// [args] reach the Windows app from its shortcut or from Windows itself (`--hidden` at sign-in).
Future<void> main(List<String> args) async {
  WidgetsFlutterBinding.ensureInitialized();
  final server = kIsWeb ? null : await ServerAddress.load();
  // The Windows app starts the servers it carries only when it talks to this PC, not to the server on
  // the internet.
  final desktop = await startDesktop(args, serversWanted: () => ServerAddress.isThisMachine(server?.current ?? ''));
  final updater = desktop?.updater ?? await startAndroidUpdater();
  Intl.defaultLocale = Dates.locale;
  await initializeDateFormatting(Dates.locale);
  final theme = await ThemeController.load(SharedThemePreference());
  runApp(WalletApp(dependencies: AppDependencies.create(theme: theme, desktop: desktop, updater: updater, server: server)));
}
