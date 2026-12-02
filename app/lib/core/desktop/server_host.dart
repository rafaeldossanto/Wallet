import 'package:flutter/foundation.dart';

/// The two Java servers the Windows app carries and starts by itself.
enum LocalServer { core, bff }

enum ServerHostPhase {
  /// Nothing asked yet, or stopped on the way out.
  idle,

  /// Starting the servers, or waiting for them to answer.
  starting,

  /// Both answer: the app can talk to the BFF.
  ready,

  /// They did not come up; [ServerHostStatus.problem] says why.
  failed,
}

enum ServerProblem {
  /// `WALLET_DATA_KEY` is not set: the core would make up a key that dies with it, and what it wrote
  /// would be unreadable the next time the app opens. It is not started.
  missingDataKey,

  /// The server stopped while starting (the database off, a wrong password, a port taken by
  /// something else): its log says what.
  exited,

  /// It did not answer in time.
  timedOut,

  /// Windows could not run it at all (a file missing from the installation).
  launchFailed,
}

@immutable
class ServerHostStatus {
  const ServerHostStatus(this.phase, {this.problem, this.server, this.exitCode, this.logs});

  static const idle = ServerHostStatus(ServerHostPhase.idle);

  final ServerHostPhase phase;
  final ServerProblem? problem;

  /// Which server the [problem] is about.
  final LocalServer? server;
  final int? exitCode;

  /// The folder with the servers' logs, for the splash to point at.
  final String? logs;
}

/// Starts the core and the BFF the installed Windows app carries, when the app opens, and stops
/// them when it quits: nothing runs while the Wallet is closed. Servers already running (started by
/// hand while developing) are used as they are and left alone.
abstract class ServerHost extends ChangeNotifier {
  ServerHostStatus get status;

  /// Brings up whichever server does not answer and waits for both. Calls made meanwhile share the
  /// same attempt; after a failure the next call tries again. True when both answer.
  Future<bool> ensureRunning();

  /// Stops the servers this app started. Called on the way out, before an update replaces their files.
  Future<void> stop();
}
