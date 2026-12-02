import 'package:flutter/foundation.dart';

import '../updates/updater.dart';
import 'desktop_settings.dart';
import 'server_host.dart';

export 'desktop_start_stub.dart' if (dart.library.io) 'desktop_start_io.dart' show startDesktop;
export 'server_host.dart';

/// What only the installed Windows app has: its window, its settings, the updater and the servers
/// it starts. `startDesktop(args)` opens the window and the tray and returns it; anywhere else (the
/// phone, the browser) it returns null.
class Desktop {
  const Desktop({required this.settings, required this.updater, required this.window, this.servers});

  final DesktopSettings settings;
  final Updater updater;
  final WindowControls window;

  /// The core and the BFF the installer carries; null in tests.
  final ServerHost? servers;
}

/// An edge or corner the window is resized from.
enum WindowEdge { top, bottom, left, right, topLeft, topRight, bottomLeft, bottomRight }

/// The frameless window, as the frame drawn in Flutter (window_frame.dart) drives it.
abstract interface class WindowControls {
  ValueListenable<bool> get isMaximized;

  Future<void> minimize();

  Future<void> toggleMaximize();

  /// The red button: to the tray or out, as [DesktopSettings.closeToTray] says.
  Future<void> close();

  Future<void> startDragging();

  Future<void> startResizing(WindowEdge edge);

  /// The blurred see-through background (or a solid one) and the system parts in the theme's
  /// brightness.
  Future<void> applyStyle({required bool translucent, required bool dark});
}
