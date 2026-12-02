import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../../core/desktop/server_host.dart';
import '../../../core/l10n/l10n.dart';
import '../../../core/session/session_controller.dart';

/// While the app checks the stored session, or when it could not reach the BFF to check it. In the
/// Windows app it is also where the servers start.
class SplashScreen extends StatelessWidget {
  const SplashScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final session = context.watch<SessionController>();
    final servers = context.watch<ServerHost?>()?.status;
    final l10n = context.l10n;
    return Scaffold(
      body: Center(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(Icons.account_balance_wallet_outlined, size: 56, color: Theme.of(context).colorScheme.primary),
              const SizedBox(height: 24),
              if (session.status == SessionStatus.unreachable) ...[
                Text(_serversReason(l10n, servers) ?? _reason(l10n, session), textAlign: TextAlign.center),
                const SizedBox(height: 16),
                FilledButton.tonal(onPressed: session.restore, child: Text(l10n.actionRetry)),
              ] else ...[
                const CircularProgressIndicator(),
                if (servers?.phase == ServerHostPhase.starting) ...[
                  const SizedBox(height: 16),
                  Text(l10n.splashStartingServers, textAlign: TextAlign.center),
                ],
              ],
            ],
          ),
        ),
      ),
    );
  }
}

/// Why the Windows app's own servers did not come up; null when they did, or there are none.
String? _serversReason(AppLocalizations l10n, ServerHostStatus? status) {
  if (status == null || status.phase != ServerHostPhase.failed) {
    return null;
  }
  final server = status.server == LocalServer.bff ? 'BFF' : 'core';
  final logs = status.logs ?? '';
  return switch (status.problem) {
    ServerProblem.missingDataKey => l10n.serversMissingDataKey,
    ServerProblem.exited => l10n.serversExited(server, logs),
    ServerProblem.timedOut => l10n.serversTimedOut(server, logs),
    ServerProblem.launchFailed => l10n.serversLaunchFailed(server),
    null => null,
  };
}

/// Offline, by default. The personal mode has two answers worth saying: the database has the wrong number of
/// accounts, and this device is outside the network the server answers (or reached it by a name, not an address).
String _reason(AppLocalizations l10n, SessionController session) => switch (session.restoreError) {
      final error? when {'auth.personal_mode_ambiguous', 'network.not_local', 'network.host_not_allowed'}.contains(error.code) =>
        l10n.errorMessage(error),
      _ => l10n.splashUnreachable,
    };
