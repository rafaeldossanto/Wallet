import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../../core/config/server_address.dart';
import '../../../core/l10n/l10n.dart';
import '../../../core/session/session_controller.dart';
import 'auth_layout.dart';
import 'server_line.dart';

/// Personal mode, a device the PC has not let in yet: the Wallet opens without a password only on the PC itself,
/// so this tells the user to open it there. The server's address can be fixed here (the phone may be pointing at
/// the wrong one), and "Tentar de novo" asks again.
class NotPairedScreen extends StatelessWidget {
  const NotPairedScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    return AuthLayout(
      subtitle: l10n.notPairedTitle,
      children: [
        Text(l10n.notPairedBody, textAlign: TextAlign.center),
        const SizedBox(height: 24),
        FilledButton(onPressed: () => context.read<SessionController>().restore(), child: Text(l10n.actionRetry)),
        if (context.watch<ServerAddress?>() case final server?) ...[
          const SizedBox(height: 8),
          ServerLine(server: server),
        ],
      ],
    );
  }
}
