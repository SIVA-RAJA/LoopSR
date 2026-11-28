import 'package:flutter_test/flutter_test.dart';
import 'package:loopsr/main.dart';

void main() {
  testWidgets('Splash transitions to HomeScreen with LoopSR branding', (
    WidgetTester tester,
  ) async {
    await tester.pumpWidget(const LoopSRApp());

    // Splash screen displays app name
    expect(find.text('LoopSR'), findsOneWidget);

    // Wait for splash timer (1300ms) and route transition
    await tester.pump(const Duration(milliseconds: 1400));
    await tester.pumpAndSettle();

    // HomeScreen displays Multi Targets Mode and ENABLE button
    expect(find.text('MULTI TARGETS MODE'), findsOneWidget);
    expect(find.text('ENABLE'), findsOneWidget);
  });
}
