import '../../../core/api/api_client.dart';
import '../../../core/api/json.dart';
import '../../../core/models/subscription.dart';

class SubscriptionsApi {
  SubscriptionsApi(this._api);

  final ApiClient _api;

  Future<Subscriptions> subscriptions() async =>
      Subscriptions.fromJson(Json.of(await _api.get('/api/subscriptions')));

  /// "Não é assinatura": the monthly charge stops showing.
  Future<void> hide(String id) => _api.post('/api/subscriptions/hidden/${Uri.encodeComponent(id)}');

  Future<void> unhide(String id) => _api.delete('/api/subscriptions/hidden/${Uri.encodeComponent(id)}');

  /// Marks a card purchase as a yearly plan.
  Future<AnnualSubscription> markAnnual(String transactionId) async => AnnualSubscription.fromJson(
      Json.of(await _api.post('/api/subscriptions/annual', body: {'transactionId': transactionId})));

  Future<void> unmarkAnnual(String id) => _api.delete('/api/subscriptions/annual/${Uri.encodeComponent(id)}');
}
