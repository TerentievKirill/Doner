import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shashlyk/catalog.dart';
import 'package:shashlyk/l10n/app_localizations.dart';
import 'package:shashlyk/orders.dart';

class QueueFixture implements OrderRepository {
  String status = 'new';
  @override
  Future<List<RowData>> queue() async => [
    {'id':1,'number':'00001','status':status,'customer_name':'Ali',
     'phone':'+77000000003','created_at':0,'comment':'Test','total':500,
     'items':<RowData>[{'name_ru':'B','quantity':1,'total':500}]}
  ];
  @override
  Future<bool> transition(int id,String current,String target) async {
    status = target;
    return true;
  }
  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

void main() {
  testWidgets('Staff can dismiss cancellation or confirm it', (tester) async {
    final repo = QueueFixture();
    final seen = <int>{};
    await tester.pumpWidget(MaterialApp(
      locale:const Locale('ru'),
      localizationsDelegates:AppLocalizations.localizationsDelegates,
      supportedLocales:AppLocalizations.supportedLocales,
      home:Scaffold(body:SingleChildScrollView(child:OrderList.staff(repo,seen))),
    ));
    await tester.pumpAndSettle();
    expect(seen,{1});
    expect(find.text('Ali'),findsOneWidget);
    Future<void> tap(String label) async {
      await tester.tap(find.text(label).last);
      await tester.pumpAndSettle();
    }
    await tap('Принять');
    expect(repo.status,'accepted');
    await tap('Отменить заказ');
    await tap('Оставить заказ');
    expect(repo.status,'accepted');
    await tap('Отменить заказ');
    await tap('Отменить заказ');
    expect(repo.status,'cancelled');
    expect(find.text('История'),findsOneWidget);
    expect(find.text('Отменить заказ'),findsNothing);
  });
}
