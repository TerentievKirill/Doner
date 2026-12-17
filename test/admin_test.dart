import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:shashlyk/admin.dart';
import 'package:shashlyk/catalog.dart';
import 'package:shashlyk/database.dart';
import 'package:shashlyk/l10n/app_localizations.dart';
import 'package:shashlyk/menu_store.dart';
import 'package:shashlyk/shop.dart';
import 'package:shashlyk/orders.dart';
import 'package:shashlyk/venue.dart';

const names = {'name_ru':'А','name_kk':'Ә'};
const product = {...names,'description_ru':'Б','description_kk':'В',
  'portion':'200 г','price':1000,'category_id':1};

class EmptyStore implements MenuStore {
  RowData? saved;
  @override
  Future<Inventory> load() async => (categories:<RowData>[],products:<RowData>[]);
  @override
  Future<void> save(bool category,int? id,RowData data) async {
    saved = data;
  }
  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

void main() {
  testWidgets('First category requires both names', (tester) async {
    final store = EmptyStore();
    await tester.pumpWidget(MaterialApp(
      locale:const Locale('ru'),
      localizationsDelegates:AppLocalizations.localizationsDelegates,
      supportedLocales:AppLocalizations.supportedLocales,
      home:Scaffold(body:SingleChildScrollView(child:AdminMenu(store))),
    ));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Добавить категорию'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Сохранить'));
    await tester.pumpAndSettle();
    expect(find.text('Заполните поле'),findsNWidgets(2));
    await tester.enterText(find.byType(TextFormField).first,'А');
    await tester.enterText(find.byType(TextFormField).last,'Ә');
    await tester.tap(find.text('Сохранить'));
    await tester.pumpAndSettle();
    expect(store.saved,names);
  });

  test('Admin edits persist, cart detects changes, history keeps snapshots', () async {
    sqfliteFfiInit();
    final dir = await Directory.systemTemp.createTemp();
    final path = '${dir.path}/app.db';
    var db = await openStore(databaseFactoryFfi,file:path);
    addTearDown(() async {
      await db.close();
      await dir.delete(recursive:true);
    });
    var store = MenuStore(db);
    var shop = Shop(db);
    await expectLater(store.save(true,null,names),throwsStateError);
    await shop.login(Venue.employee,Venue.code);
    await expectLater(store.save(true,null,names),throwsStateError);
    await shop.logout();
    await shop.login(Venue.admin,Venue.code);
    await store.save(true,null,names);
    await store.save(true,null,names);
    await store.save(true,2,{...names,'name_ru':'В'});
    await store.reorder([2,1]);
    await expectLater(store.save(false,null,{...product,'price':0}),throwsArgumentError);
    final temp = await File('${dir.path}/input.jpg').writeAsBytes([1,2,3]);
    final photo = await storePhoto(temp,dir);
    await temp.delete();
    await store.save(false,null,{...product,'photo':photo.path});
    await expectLater(store.remove(true,1),throwsA(isA<NonEmptyCategory>()));
    await db.close();
    db = await openStore(databaseFactoryFfi,file:path);
    store = MenuStore(db);
    shop = Shop(db);
    final saved = await store.load();
    expect(saved.categories.first['name_ru'],'В');
    expect(await File(saved.products.single['photo'] as String).readAsBytes(),[1,2,3]);
    await shop.logout();
    await shop.login('7000000003',Venue.code);
    final id = shop.user!['id'] as int;
    await shop.change(1,2);
    final orders = OrderRepository(db);
    await orders.place(id,shop.rows,'Ali','');
    await shop.change(1,1);
    await shop.logout();
    await shop.login(Venue.admin,Venue.code);
    await store.save(false,1,{...product,'category_id':2,'price':1200,'name_ru':'Г'});
    await store.remove(true,1);
    final menu = await CatalogRepository().read(db);
    expect(menu.single.dishes.single.price,1200);
    await store.toggle(1,false);
    expect(await CatalogRepository().read(db),isEmpty);
    await store.toggle(1,true);
    await store.remove(false,1);
    await shop.logout();
    await shop.login('7000000003',Venue.code);
    expect(shop.rows.single['available'],isNull);
    final order = (await orders.history(id)).single;
    expect(order['total'],2000);
    expect((order['items'] as List).single['name_ru'],'А');
  });
}
