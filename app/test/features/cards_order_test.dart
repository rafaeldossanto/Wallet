import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:wallet/app.dart';
import 'package:wallet/core/models/credit_card.dart';
import 'package:wallet/core/state/data_changes.dart';
import 'package:wallet/core/state/loadable.dart';
import 'package:wallet/features/cards/data/cards_api.dart';
import 'package:wallet/features/cards/presentation/cards_screen.dart';

import '../support/fake_bff.dart';
import '../support/fixtures.dart';

void main() {
  setUpAll(setUpLocale);

  late FakeBff bff;

  setUp(() => bff = FakeBff());

  const demo = 'Cartão Demo •••• 5162';
  const purple = 'Cartão Roxo •••• 4821';
  final demoCard = Fixtures.card();
  final purpleCard = Fixtures.card(accountId: Fixtures.secondCardId, name: 'Cartão Roxo', digits: '4821');
  const orderPath = '/api/cards/order';

  List<String> idsOf(Object? body) => [for (final id in (body! as Map)['accountIds'] as List) id as String];

  /// The server keeps what was last saved and serves the cards in that order.
  List<Map<String, Object?>> Function() serverOrder(List<Map<String, Object?>> initial) {
    var current = initial;
    bff.on('PUT', orderPath, (request) async {
      final ids = idsOf(request.data);
      current = [for (final id in ids) current.firstWhere((card) => card['accountId'] == id)];
      return const FakeResponse(null, status: 204);
    });
    bff.on('GET', '/api/cards', (_) async => FakeResponse(current));
    return () => current;
  }

  group('the controller', () {
    CardsController controllerFor({DataChanges? changes}) =>
        CardsController(CardsApi(fakeClient(bff)), dataChanges: changes);

    List<String> labels(CardsController controller) =>
        [for (final card in (controller.state as Loaded<List<CreditCard>>).value) card.name];

    test('moves the card at once, saves every id in the new order and rings DataChanges', () async {
      serverOrder([demoCard, purpleCard]);
      final changes = DataChanges();
      var rang = 0;
      changes.addListener(() => rang++);
      final controller = controllerFor(changes: changes);
      await controller.load();

      final saving = controller.move(1, 0);
      expect(labels(controller), ['Cartão Roxo', 'Cartão Demo']);
      expect(await saving, isNull);

      expect(bff.calls('PUT', orderPath).single.data, {
        'accountIds': [Fixtures.secondCardId, Fixtures.cardId],
      });
      expect(rang, 1);
      await pumpEventQueue();
      expect(labels(controller), ['Cartão Roxo', 'Cartão Demo']);
    });

    test('a failed save puts the old order back, returns the error and tells nobody', () async {
      serverOrder([demoCard, purpleCard]);
      bff.error('PUT', orderPath, 422, 'cards.invalid_order');
      final changes = DataChanges();
      var rang = 0;
      changes.addListener(() => rang++);
      final controller = controllerFor(changes: changes);
      await controller.load();

      final saving = controller.move(1, 0);
      expect(labels(controller), ['Cartão Roxo', 'Cartão Demo']);
      final error = await saving;

      expect(error?.code, 'cards.invalid_order');
      expect(labels(controller), ['Cartão Demo', 'Cartão Roxo']);
      expect(rang, 0);
    });

    test('a drag during a save sends the newest order, and the older save finishing changes nothing', () async {
      serverOrder([demoCard, purpleCard]);
      final first = Completer<void>();
      var puts = 0;
      bff.on('PUT', orderPath, (request) async {
        if (puts++ == 0) {
          await first.future;
        }
        return const FakeResponse(null, status: 204);
      });
      final controller = controllerFor();
      await controller.load();

      final older = controller.move(1, 0);
      final newer = controller.move(1, 0);
      first.complete();
      await Future.wait([older, newer]);

      expect([for (final request in bff.calls('PUT', orderPath)) idsOf(request.data)], [
        [Fixtures.secondCardId, Fixtures.cardId],
        [Fixtures.cardId, Fixtures.secondCardId],
      ]);
      expect(labels(controller), ['Cartão Demo', 'Cartão Roxo']);
    });

    test('a failure of an older save is not shown once a newer drag replaced it', () async {
      serverOrder([demoCard, purpleCard]);
      final first = Completer<void>();
      var puts = 0;
      bff.on('PUT', orderPath, (request) async {
        if (puts++ == 0) {
          await first.future;
          return const FakeResponse({'code': 'cards.invalid_order', 'message': 'x'}, status: 422);
        }
        return const FakeResponse(null, status: 204);
      });
      final controller = controllerFor();
      await controller.load();

      final older = controller.move(1, 0);
      final newer = controller.move(1, 0);
      first.complete();

      expect(await older, isNull);
      expect(await newer, isNull);
      expect(labels(controller), ['Cartão Demo', 'Cartão Roxo']);
    });

    test('a reload while a save is going keeps the order on screen', () async {
      serverOrder([demoCard, purpleCard]);
      final gate = Completer<void>();
      bff.on('PUT', orderPath, (_) async {
        await gate.future;
        return const FakeResponse(null, status: 204);
      });
      final controller = controllerFor();
      await controller.load();

      final saving = controller.move(1, 0);
      await controller.refresh();
      expect(labels(controller), ['Cartão Roxo', 'Cartão Demo']);
      gate.complete();
      await saving;
    });
  });

  group('cards screen', () {
    Future<void> openApp(WidgetTester tester, {Size size = const Size(1280, 1400)}) async {
      tester.view.physicalSize = size;
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      await tester.pumpWidget(WalletApp(dependencies: fakeDependencies(bff)));
      await tester.pumpAndSettle();
    }

    Future<void> openCards(WidgetTester tester, {Size size = const Size(1280, 1400)}) async {
      await openApp(tester, size: size);
      final wide = size.width >= 900;
      await tester.tap(wide
          ? find.byTooltip('Cartões')
          : find.descendant(of: find.byType(NavigationBar), matching: find.text('Cartões')));
      await tester.pumpAndSettle();
    }

    void signedInWith(List<Map<String, Object?>> cards) {
      bff.signedIn();
      bff.json('GET', '/api/home', Fixtures.home());
      bff.json('GET', '/api/subscriptions', Fixtures.subscriptions());
      bff.json('GET', '/api/cards', cards);
    }

    /// The cards' titles, top to bottom, leaving out the same names in the subscriptions panel.
    List<String> shownOrder(WidgetTester tester) {
      final titles = [
        for (final label in const [demo, purple])
          (label, tester.getTopLeft(find.descendant(of: find.byType(ReorderableListView), matching: find.text(label))).dy),
      ]..sort((first, second) => first.$2.compareTo(second.$2));
      return [for (final (label, _) in titles) label];
    }

    Future<void> drag(WidgetTester tester, Finder handle, Offset by) async {
      final gesture = await tester.startGesture(tester.getCenter(handle));
      await tester.pump(const Duration(milliseconds: 50));
      await gesture.moveBy(Offset(0, by.dy / 4));
      await tester.pump(const Duration(milliseconds: 50));
      await gesture.moveBy(Offset(0, by.dy));
      await tester.pump(const Duration(milliseconds: 50));
      await gesture.up();
      await tester.pumpAndSettle();
    }

    testWidgets('dragging the second card to the top reorders the screen and saves the ids', (tester) async {
      signedInWith([demoCard, purpleCard]);
      serverOrder([demoCard, purpleCard]);
      await openCards(tester);
      expect(shownOrder(tester), [demo, purple]);

      await drag(tester, find.byIcon(Icons.drag_indicator).at(1), const Offset(0, -600));

      expect(shownOrder(tester), [purple, demo]);
      expect(bff.calls('PUT', orderPath).single.data, {
        'accountIds': [Fixtures.secondCardId, Fixtures.cardId],
      });
    });

    testWidgets('the handle says how to use it', (tester) async {
      signedInWith([demoCard, purpleCard]);
      await openCards(tester);

      expect(find.byTooltip('Arraste para mudar a ordem'), findsNWidgets(2));
    });

    testWidgets('holding a card anywhere also drags it on a phone', (tester) async {
      signedInWith([demoCard, purpleCard]);
      serverOrder([demoCard, purpleCard]);
      await openCards(tester, size: const Size(400, 2400));

      final gesture = await tester.startGesture(tester.getCenter(find.text('Vencimento').last));
      await tester.pump(const Duration(milliseconds: 700));
      for (var step = 0; step < 30; step++) {
        await gesture.moveBy(const Offset(0, -20));
        await tester.pump(const Duration(milliseconds: 20));
      }
      await gesture.up();
      await tester.pumpAndSettle();

      expect(bff.calls('PUT', orderPath).single.data, {
        'accountIds': [Fixtures.secondCardId, Fixtures.cardId],
      });
    });

    testWidgets('a 422 puts the order back and says why in Portuguese', (tester) async {
      signedInWith([demoCard, purpleCard]);
      bff.error('PUT', orderPath, 422, 'cards.invalid_order');
      await openCards(tester);

      await drag(tester, find.byIcon(Icons.drag_indicator).at(1), const Offset(0, -600));

      expect(bff.calls('PUT', orderPath), hasLength(1));
      expect(shownOrder(tester), [demo, purple]);
      expect(find.text('Não deu para salvar a ordem dos cartões. Atualize a tela e tente de novo.'), findsOneWidget);
    });

    testWidgets('a single card has no handle', (tester) async {
      signedInWith([demoCard]);
      await openCards(tester);

      expect(find.text(demo), findsWidgets);
      expect(find.byIcon(Icons.drag_indicator), findsNothing);
      expect(find.byTooltip('Arraste para mudar a ordem'), findsNothing);
    });

    testWidgets('the subscriptions panel groups by the order of the cards on the screen', (tester) async {
      signedInWith([purpleCard, demoCard]);
      await openCards(tester);

      // The second card's charge comes before the first card's two.
      expect(tester.getTopLeft(find.text('MUSICA PREMIUM')).dy, lessThan(tester.getTopLeft(find.text('STREAMING VIDEO')).dy));
    });

    testWidgets('dragging a card moves its group in the subscriptions panel too', (tester) async {
      signedInWith([demoCard, purpleCard]);
      serverOrder([demoCard, purpleCard]);
      await openCards(tester);
      expect(tester.getTopLeft(find.text('STREAMING VIDEO')).dy, lessThan(tester.getTopLeft(find.text('MUSICA PREMIUM')).dy));

      await drag(tester, find.byIcon(Icons.drag_indicator).at(1), const Offset(0, -600));

      expect(tester.getTopLeft(find.text('MUSICA PREMIUM')).dy, lessThan(tester.getTopLeft(find.text('STREAMING VIDEO')).dy));
    });

    testWidgets('the overview shows the cards in the order the server sent', (tester) async {
      signedInWith([purpleCard, demoCard]);
      bff.json('GET', '/api/home', {
        ...Fixtures.home(),
        'creditCards': [purpleCard, demoCard],
      });
      await openApp(tester, size: const Size(400, 3000));

      expect(tester.getTopLeft(find.text(purple)).dy, lessThan(tester.getTopLeft(find.text(demo)).dy));
    });

    testWidgets('the overview reloads after a save', (tester) async {
      signedInWith([demoCard, purpleCard]);
      serverOrder([demoCard, purpleCard]);
      var home = 0;
      bff.on('GET', '/api/home', (_) async {
        home++;
        return FakeResponse(Fixtures.home());
      });
      await openCards(tester);
      final before = home;

      await drag(tester, find.byIcon(Icons.drag_indicator).at(1), const Offset(0, -600));

      expect(home, greaterThan(before));
    });
  });
}
