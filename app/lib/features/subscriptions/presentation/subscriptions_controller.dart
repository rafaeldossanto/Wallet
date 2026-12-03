import '../../../core/api/api_exception.dart';
import '../../../core/models/subscription.dart';
import '../../../core/state/loadable.dart';
import '../data/subscriptions_api.dart';

/// The subscriptions on the cards, shared by the cards screen, the overview and the statement
/// (which marks the yearly ones). A change fetches the list again, so the totals are the
/// server's.
class SubscriptionsController extends LoadController<Subscriptions> {
  SubscriptionsController(this._api, {super.dataChanges});

  final SubscriptionsApi _api;

  @override
  Future<Subscriptions> fetch() => _api.subscriptions();

  /// What is known of a card purchase: its yearly plan, or null when it is not one. Null as well
  /// while the list has not loaded.
  AnnualSubscription? annualOf(String transactionId) {
    final current = state;
    return current is Loaded<Subscriptions> ? current.value.annualOf(transactionId) : null;
  }

  /// Whether the list is there to say if a purchase is marked.
  bool get isLoaded => state is Loaded<Subscriptions>;

  /// Each change returns null when it worked, or why it did not.
  Future<ApiException?> hide(String id) => _change(() => _api.hide(id));

  Future<ApiException?> unhide(String id) => _change(() => _api.unhide(id));

  Future<ApiException?> markAnnual(String transactionId) => _change(() => _api.markAnnual(transactionId));

  Future<ApiException?> unmarkAnnual(String id) => _change(() => _api.unmarkAnnual(id));

  Future<ApiException?> _change(Future<Object?> Function() request) async {
    try {
      await request();
    } on ApiException catch (error) {
      return error;
    }
    await refresh();
    return null;
  }
}
