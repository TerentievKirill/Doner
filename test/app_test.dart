import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:shashlyk/main.dart';

void main() {
  testWidgets('Empty catalog, navigation and saved language', (tester) async {
    SharedPreferences.setMockInitialValues({});
    final prefs = await SharedPreferences.getInstance();
    tester.view.physicalSize = const Size(320, 640);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    await tester.pumpWidget(AbayaApp(prefs, loader: () async => []));
    await tester.pumpAndSettle();
    expect(find.text('Меню скоро появится'), findsOneWidget);
    await tester.tap(find.text('Корзина'));
    await tester.pumpAndSettle();
    expect(find.text('Корзина пуста'), findsOneWidget);
    await tester.tap(find.text('Профиль'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Қазақша'));
    await tester.pumpAndSettle();
    expect(prefs.getString('language'), 'kk');
    await tester.pumpWidget(const SizedBox());
    await tester.pumpWidget(AbayaApp(prefs, loader: () async => []));
    await tester.pumpAndSettle();
    expect(find.text('Мәзір жақында шығады'), findsOneWidget);
    await tester.tap(find.text('Тапсырыстар'));
    await tester.pumpAndSettle();
    expect(find.text('Әзірге тапсырыс жоқ'), findsOneWidget);
  });
}
