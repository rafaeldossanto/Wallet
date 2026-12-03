import 'package:flutter/widgets.dart';

import '../api/api_exception.dart';
import '../format/dates.dart';
import 'app_localizations.dart';

export 'app_localizations.dart';

extension L10nContext on BuildContext {
  AppLocalizations get l10n => AppLocalizations.of(this);
}

extension BillMessages on AppLocalizations {
  /// `Vence em 10/10/2026`, or `Venceu em 10/09/2026` once the day has passed.
  String billDue(DateTime dueDate, {DateTime? now}) => dueDate.isBefore(Dates.today(now))
      ? cardBillPastDue(Dates.short(dueDate))
      : cardBillDue(Dates.short(dueDate));
}

/// The BFF's and core's error codes, as sentences. Unknown codes get the generic one, so a new
/// code on the server never shows up as English to the user.
extension ErrorMessages on AppLocalizations {
  String errorMessage(ApiException error, {DateTime? now}) => switch (error.code) {
        ApiException.networkUnreachable => errorNetworkUnreachable,
        ApiException.networkTimeout => errorNetworkTimeout,
        'auth.personal_mode_ambiguous' => errorPersonalModeAmbiguous,
        'network.not_local' => errorNetworkNotLocal,
        'network.host_not_allowed' => errorNetworkHostNotAllowed,
        'auth.invalid_credentials' => errorInvalidCredentials,
        'auth.wrong_password' => errorWrongPassword,
        'auth.locked' => _locked(error.lockedUntil, now ?? DateTime.now()),
        'auth.email_taken' => errorEmailTaken,
        'auth.registration_closed' => errorRegistrationClosed,
        'auth.email_unchanged' => errorEmailUnchanged,
        'auth.link_invalid' => errorLinkInvalid,
        'auth.busy' || 'service.busy' => errorBusy,
        'auth.two_factor_required' => errorTwoFactorRequired,
        'auth.invalid_two_factor_code' => errorInvalidTwoFactorCode,
        'two_factor.invalid_code' => errorTwoFactorSetupCode,
        'two_factor.not_set_up' => errorTwoFactorNotSetUp,
        'two_factor.already_enabled' => errorTwoFactorAlreadyEnabled,
        'two_factor.not_enabled' => errorTwoFactorNotEnabled,
        'auth.invalid_refresh_token' || 'auth.refresh_reused' || 'auth.unauthenticated' => errorSessionExpired,
        'validation.failed' => errorValidation,
        'rate_limit.exceeded' => errorRateLimited,
        'rate_limit.connections' => errorConnectAttempts,
        'bff.core_unavailable' || 'provider.unavailable' => errorServiceUnavailable,
        'provider.not_configured' => errorProviderNotConfigured,
        'provider.auth_failed' => errorProviderAuthFailed,
        'provider.updating' => errorProviderUpdating,
        'connection.item_not_found' || 'provider.not_found' => errorItemNotFound,
        'connection.already_linked' => errorAlreadyLinked,
        'connection.limit_reached' => errorConnectionLimit,
        'connection.not_found' || 'connection.gone' => errorConnectionGone,
        'connection.needs_attention' => errorConnectionNeedsAttention,
        'connection.consent_expired' => errorConsentExpired,
        'connection.consent_not_renewed' => errorConsentNotRenewed,
        'legal.terms_outdated' => errorTermsOutdated,
        'sync.too_soon' => errorSyncTooSoon,
        'sync.in_progress' => errorSyncInProgress,
        'account.not_found' => errorAccountNotFound,
        'period.invalid' || 'period.too_long' || 'page.invalid' || 'request.invalid_parameter' => errorInvalidFilter,
        'planning.fixed_expense_not_found' => errorFixedExpenseNotFound,
        'planning.fixed_expense_limit' => errorFixedExpenseLimit,
        'planning.fixed_expense_suggestion_not_found' => errorFixedExpenseSuggestionNotFound,
        'subscriptions.transaction_not_found' => errorSubscriptionTransactionNotFound,
        'subscriptions.not_a_card_purchase' => errorSubscriptionNotACardPurchase,
        'subscriptions.monthly_not_found' || 'subscriptions.annual_not_found' => errorSubscriptionNotFound,
        'cards.invalid_order' => errorCardsInvalidOrder,
        _ => errorUnexpected,
      };

  /// `Tente de novo às 17:16`, with the day too when the lock ends on another one, the minute
  /// rounded up so the time shown never comes before the lock ends. Without the moment (an older
  /// core), the generic sentence.
  String _locked(DateTime? lockedUntil, DateTime now) {
    if (lockedUntil == null) {
      return errorAuthLocked;
    }
    final until = Dates.ceilToMinute(lockedUntil);
    final sameDay = Dates.today(until) == Dates.today(now);
    return errorAuthLockedUntil(
        sameDay ? lockedUntilToday(Dates.time(until)) : lockedUntilDay(Dates.short(until), Dates.time(until)));
  }
}
