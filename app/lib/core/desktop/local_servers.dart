import 'dart:async';
import 'dart:io';

import 'server_host.dart';

/// A server process as [LocalServers] needs it; [Process] in the app, a fake in the tests.
abstract interface class ServerProcess {
  int get pid;
  Future<int> get exitCode;
  Stream<List<int>> get stdout;
  Stream<List<int>> get stderr;
  bool kill();
}

typedef ServerLauncher = Future<ServerProcess> Function(String executable, List<String> arguments,
    {required String workingDirectory});

/// True when [uri] answers 200.
typedef HealthProbe = Future<bool> Function(Uri uri);

/// Ties a started process to the app's lifetime (a Windows job object), so it dies with the app
/// even when the app is killed or crashes.
abstract interface class ProcessJob {
  void adopt(int pid);
}

/// What the installer puts in `{app}\server`: a Java runtime cut down with jlink, and the two jars.
class _Spec {
  const _Spec(this.server, this.jar, this.port, this.heap);

  final LocalServer server;
  final String jar;
  final int port;
  final String heap;

  /// `/livez` answers from memory once the server is up; on the core that is after the database
  /// migrations, so it also says the database is there. 127.0.0.1 and not `localhost`: the BFF's
  /// personal mode only answers a host that is an address.
  Uri get health => Uri.parse('http://127.0.0.1:$port/livez');

  String get logName => '${server.name}.log';
}

const _core = _Spec(LocalServer.core, 'core.jar', 8081, '512m');
const _bff = _Spec(LocalServer.bff, 'bff.jar', 8080, '256m');

/// The [ServerHost] of the installed Windows app. The core and the BFF start in parallel (the BFF
/// reads the core's keys on its first request, not when it starts), each logging to its own file
/// in [logs]; the file of the run before is kept as `*.previous.log`.
class LocalServers extends ServerHost {
  LocalServers({
    required this.home,
    required this.logs,
    required this._environment,
    required this._launch,
    required this._probe,
    this._job,
    this._wanted,
    this.timeout = const Duration(minutes: 2),
    this.pollEvery = const Duration(milliseconds: 400),
  });

  /// `{app}\server`. Missing when the app runs from `flutter run`: the servers are then started by
  /// hand, as before, and this host does nothing.
  final Directory home;
  final Directory logs;
  final Duration timeout;
  final Duration pollEvery;
  final Map<String, String> _environment;
  final ServerLauncher _launch;
  final HealthProbe _probe;
  final ProcessJob? _job;

  /// False when the app talks to a BFF elsewhere (the server on the internet): nothing is started.
  final bool Function()? _wanted;

  final _started = <LocalServer, _Running>{};
  ServerHostStatus _status = ServerHostStatus.idle;
  Future<bool>? _attempt;

  @override
  ServerHostStatus get status => _status;

  @override
  Future<bool> ensureRunning() => _attempt ??= _run().whenComplete(() => _attempt = null);

  Future<bool> _run() async {
    if (!home.existsSync() || !(_wanted?.call() ?? true)) {
      _setStatus(const ServerHostStatus(ServerHostPhase.ready));
      return true;
    }
    _setStatus(const ServerHostStatus(ServerHostPhase.starting));
    final specs = [_core, _bff];
    final up = await Future.wait(specs.map((spec) => _probe(spec.health)));
    final waiting = <_Spec>[];
    for (final (index, spec) in specs.indexed) {
      if (up[index]) {
        continue;
      }
      waiting.add(spec);
      final failure = await _start(spec);
      if (failure != null) {
        await _stopStarted();
        _setStatus(failure);
        return false;
      }
    }
    final failure = await _waitFor(waiting);
    if (failure != null) {
      await _stopStarted();
      _setStatus(failure);
      return false;
    }
    _setStatus(const ServerHostStatus(ServerHostPhase.ready));
    return true;
  }

  /// Null when it started; the failure otherwise.
  Future<ServerHostStatus?> _start(_Spec spec) async {
    if (spec.server == LocalServer.core && (_environment['WALLET_DATA_KEY'] ?? '').trim().isEmpty) {
      return _failure(ServerProblem.missingDataKey, spec.server);
    }
    // A process of ours that no longer answers (it stopped, or hangs) is replaced.
    _started.remove(spec.server)?.process.kill();
    final java = '${home.path}${Platform.pathSeparator}runtime${Platform.pathSeparator}bin'
        '${Platform.pathSeparator}${Platform.isWindows ? 'javaw.exe' : 'java'}';
    final IOSink log;
    final ServerProcess process;
    try {
      log = _openLog(spec);
      process = await _launch(java, _arguments(spec), workingDirectory: home.path);
    } on Exception {
      return _failure(ServerProblem.launchFailed, spec.server);
    }
    _job?.adopt(process.pid);
    final running = _Running(process);
    _started[spec.server] = running;
    unawaited(_pipe(process, log));
    unawaited(process.exitCode.then((code) => running.exitCode = code));
    return null;
  }

  /// No console (javaw), a small heap each and the quick compiler: the servers of one person's
  /// app are idle most of the time, and starting fast matters more than peak speed.
  List<String> _arguments(_Spec spec) => [
        '-Xmx${spec.heap}',
        '-XX:+UseSerialGC',
        '-XX:TieredStopAtLevel=1',
        '-Xshare:auto',
        '-Dfile.encoding=UTF-8',
        '-jar',
        '${home.path}${Platform.pathSeparator}${spec.jar}',
      ];

  IOSink _openLog(_Spec spec) {
    logs.createSync(recursive: true);
    final file = File('${logs.path}${Platform.pathSeparator}${spec.logName}');
    if (file.existsSync()) {
      file.renameSync('${logs.path}${Platform.pathSeparator}${spec.server.name}.previous.log');
    }
    return file.openWrite();
  }

  static Future<void> _pipe(ServerProcess process, IOSink log) async {
    try {
      await Future.wait([
        process.stdout.listen(log.add).asFuture<void>(),
        process.stderr.listen(log.add).asFuture<void>(),
      ]);
    } on Object {
      // The process went away mid-write; whatever reached the file stays.
    } finally {
      await log.close();
    }
  }

  /// Null once all of [specs] answer; the failure when one stops or time runs out.
  Future<ServerHostStatus?> _waitFor(List<_Spec> specs) async {
    final pending = [...specs];
    final deadline = DateTime.now().add(timeout);
    while (pending.isNotEmpty) {
      for (final spec in [...pending]) {
        final code = _started[spec.server]?.exitCode;
        if (code != null) {
          return _failure(ServerProblem.exited, spec.server, exitCode: code);
        }
        if (await _probe(spec.health)) {
          pending.remove(spec);
        }
      }
      if (pending.isEmpty) {
        break;
      }
      if (DateTime.now().isAfter(deadline)) {
        return _failure(ServerProblem.timedOut, pending.first.server);
      }
      await Future<void>.delayed(pollEvery);
    }
    return null;
  }

  ServerHostStatus _failure(ServerProblem problem, LocalServer server, {int? exitCode}) =>
      ServerHostStatus(ServerHostPhase.failed, problem: problem, server: server, exitCode: exitCode, logs: logs.path);

  @override
  Future<void> stop() async {
    await _stopStarted();
    _setStatus(ServerHostStatus.idle);
  }

  Future<void> _stopStarted() async {
    final running = [..._started.values];
    _started.clear();
    for (final server in running) {
      server.process.kill();
    }
    await Future.wait(running.map((server) => server.process.exitCode.timeout(
          const Duration(seconds: 5),
          onTimeout: () => -1,
        )));
  }

  void _setStatus(ServerHostStatus status) {
    _status = status;
    notifyListeners();
  }
}

class _Running {
  _Running(this.process);

  final ServerProcess process;
  int? exitCode;
}

/// [Process.start] as a [ServerLauncher].
Future<ServerProcess> startProcess(String executable, List<String> arguments, {required String workingDirectory}) async =>
    _IoProcess(await Process.start(executable, arguments, workingDirectory: workingDirectory));

class _IoProcess implements ServerProcess {
  _IoProcess(this._process);

  final Process _process;

  @override
  int get pid => _process.pid;

  @override
  Future<int> get exitCode => _process.exitCode;

  @override
  Stream<List<int>> get stdout => _process.stdout;

  @override
  Stream<List<int>> get stderr => _process.stderr;

  @override
  bool kill() => _process.kill();
}

/// A GET with a short timeout; anything but 200, or no answer, is down.
Future<bool> probeHealth(Uri uri) async {
  final client = HttpClient()..connectionTimeout = const Duration(seconds: 1);
  try {
    final request = await client.getUrl(uri).timeout(const Duration(seconds: 2));
    final response = await request.close().timeout(const Duration(seconds: 2));
    await response.drain<void>();
    return response.statusCode == HttpStatus.ok;
  } on Exception {
    return false;
  } finally {
    client.close(force: true);
  }
}
