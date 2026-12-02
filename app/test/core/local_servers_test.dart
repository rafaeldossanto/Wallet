import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:wallet/core/desktop/local_servers.dart';
import 'package:wallet/core/desktop/server_host.dart';
import 'package:wallet/core/desktop/windows_process_job.dart';

class _FakeProcess implements ServerProcess {
  _FakeProcess(this.pid);

  @override
  final int pid;
  final _exit = Completer<int>();
  final _out = StreamController<List<int>>();
  final _err = StreamController<List<int>>();
  bool killed = false;

  void print(String line) => _out.add(utf8.encode('$line\n'));

  void exit(int code) {
    if (!_exit.isCompleted) {
      _exit.complete(code);
      unawaited(_out.close());
      unawaited(_err.close());
    }
  }

  @override
  Future<int> get exitCode => _exit.future;

  @override
  Stream<List<int>> get stdout => _out.stream;

  @override
  Stream<List<int>> get stderr => _err.stream;

  @override
  bool kill() {
    killed = true;
    exit(-1);
    return true;
  }
}

class _Job implements ProcessJob {
  final adopted = <int>[];

  @override
  void adopt(int pid) => adopted.add(pid);
}

void main() {
  late Directory root;
  late Directory home;
  late Directory logs;
  late Map<int, bool> up;
  late List<(String, List<String>)> launched;
  late Map<String, _FakeProcess> processes;
  late _Job job;

  /// What a launched jar does once started: comes up (true), or not yet (false).
  late bool Function(String jar) comesUp;

  setUp(() {
    root = Directory.systemTemp.createTempSync('wallet-servers');
    home = Directory('${root.path}/server')..createSync();
    logs = Directory('${root.path}/logs');
    up = {8081: false, 8080: false};
    launched = [];
    processes = {};
    job = _Job();
    comesUp = (_) => true;
  });

  tearDown(() => root.deleteSync(recursive: true));

  LocalServers servers({Map<String, String>? environment, Duration timeout = const Duration(seconds: 2)}) =>
      LocalServers(
        home: home,
        logs: logs,
        environment: environment ?? {'WALLET_DATA_KEY': 'a-key'},
        launch: (executable, arguments, {required workingDirectory}) async {
          launched.add((executable, arguments));
          final jar = arguments.last.split(Platform.pathSeparator).last;
          final process = _FakeProcess(1000 + launched.length);
          processes[jar] = process;
          if (comesUp(jar)) {
            up[jar == 'core.jar' ? 8081 : 8080] = true;
          }
          return process;
        },
        probe: (uri) async => up[uri.port] ?? false,
        job: job,
        timeout: timeout,
        pollEvery: const Duration(milliseconds: 5),
      );

  List<String> jars() => [for (final (_, arguments) in launched) arguments.last.split(Platform.pathSeparator).last];

  test('run from flutter run, without the bundled servers, it starts nothing', () async {
    home.deleteSync();
    final host = servers();

    expect(await host.ensureRunning(), isTrue);

    expect(launched, isEmpty);
    expect(host.status.phase, ServerHostPhase.ready);
  });

  test('pointed at the server on the internet, the app starts nothing', () async {
    final host = LocalServers(
      home: home,
      logs: logs,
      environment: {'WALLET_DATA_KEY': 'a-key'},
      launch: (executable, arguments, {required workingDirectory}) async => throw StateError('nothing to start'),
      probe: (_) async => false,
      wanted: () => false,
    );

    expect(await host.ensureRunning(), isTrue);

    expect(host.status.phase, ServerHostPhase.ready);
  });

  test('servers already running are used as they are', () async {
    up = {8081: true, 8080: true};
    final host = servers();

    expect(await host.ensureRunning(), isTrue);

    expect(launched, isEmpty);
  });

  test('starts both with the bundled Java, ties them to the job and is ready once both answer', () async {
    final host = servers();
    final phases = <ServerHostPhase>[];
    host.addListener(() => phases.add(host.status.phase));

    expect(await host.ensureRunning(), isTrue);

    expect(jars(), unorderedEquals(['core.jar', 'bff.jar']));
    final (executable, arguments) = launched.first;
    expect(executable, endsWith(Platform.isWindows ? r'runtime\bin\javaw.exe' : 'runtime/bin/java'));
    expect(arguments, containsAllInOrder(['-jar']));
    expect(job.adopted, hasLength(2));
    expect(phases, [ServerHostPhase.starting, ServerHostPhase.ready]);
  });

  test('only the one that is down is started', () async {
    up[8081] = true;
    final host = servers();

    expect(await host.ensureRunning(), isTrue);

    expect(jars(), ['bff.jar']);
  });

  test('without WALLET_DATA_KEY the core is not started: its data would be unreadable next time', () async {
    final host = servers(environment: {});

    expect(await host.ensureRunning(), isFalse);

    expect(launched, isEmpty);
    expect(host.status.phase, ServerHostPhase.failed);
    expect(host.status.problem, ServerProblem.missingDataKey);
    expect(host.status.server, LocalServer.core);
  });

  test('a server that stops while starting fails with its exit code, and the other one is stopped too', () async {
    comesUp = (jar) => jar == 'bff.jar';
    final host = servers();

    final running = host.ensureRunning();
    await Future<void>.delayed(const Duration(milliseconds: 20));
    processes['core.jar']!.exit(1);

    expect(await running, isFalse);
    expect(host.status.problem, ServerProblem.exited);
    expect(host.status.server, LocalServer.core);
    expect(host.status.exitCode, 1);
    expect(host.status.logs, logs.path);
    expect(processes['bff.jar']!.killed, isTrue);
  });

  test('a server that never answers times out and is stopped', () async {
    comesUp = (_) => false;
    final host = servers(timeout: const Duration(milliseconds: 50));

    expect(await host.ensureRunning(), isFalse);

    expect(host.status.problem, ServerProblem.timedOut);
    expect(processes.values.every((process) => process.killed), isTrue);
  });

  test('a launch that Windows refuses is reported as such', () async {
    final host = LocalServers(
      home: home,
      logs: logs,
      environment: {'WALLET_DATA_KEY': 'a-key'},
      launch: (executable, arguments, {required workingDirectory}) => throw const ProcessException('javaw', []),
      probe: (_) async => false,
    );

    expect(await host.ensureRunning(), isFalse);

    expect(host.status.problem, ServerProblem.launchFailed);
  });

  test('two calls at once share one attempt', () async {
    final host = servers();

    await Future.wait([host.ensureRunning(), host.ensureRunning()]);

    expect(launched, hasLength(2));
  });

  test('after a failure the next call tries again', () async {
    comesUp = (_) => false;
    final host = servers(timeout: const Duration(milliseconds: 30));
    expect(await host.ensureRunning(), isFalse);

    comesUp = (_) => true;
    expect(await host.ensureRunning(), isTrue);

    expect(launched, hasLength(4));
  });

  test('stopping ends what it started and leaves alone what it found running', () async {
    up[8081] = true;
    final host = servers();
    await host.ensureRunning();

    await host.stop();

    expect(processes.keys, ['bff.jar']);
    expect(processes['bff.jar']!.killed, isTrue);
    expect(host.status.phase, ServerHostPhase.idle);
  });

  test('each server logs to its own file, and the run before is kept', () async {
    logs.createSync();
    File('${logs.path}/core.log').writeAsStringSync('the run before\n');
    final host = servers();
    await host.ensureRunning();

    processes['core.jar']!
      ..print('Started CoreApplication')
      ..exit(0);
    await Future<void>.delayed(const Duration(milliseconds: 20));

    expect(File('${logs.path}/core.log').readAsStringSync(), contains('Started CoreApplication'));
    expect(File('${logs.path}/core.previous.log').readAsStringSync(), 'the run before\n');
    expect(File('${logs.path}/bff.log').existsSync(), isTrue);
  });

  test('the job object carries the 144 bytes Windows expects on x64', () {
    expect(WindowsProcessJob.limitInformationSize, 144);
  });
}
