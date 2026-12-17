import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:shashlyk/catalog.dart';
import 'package:shashlyk/database.dart';
import 'package:shashlyk/seed.dart';
import 'package:shashlyk/shop.dart';
import 'package:shashlyk/orders.dart';
import 'package:shashlyk/venue.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  sqfliteFfiInit();
  test('Bundled menu, photos and checkout survive one-time import', () async {
    final db = await openStore(databaseFactoryFfi,file:inMemoryDatabasePath);
    addTearDown(db.close);
    await installMenu(db);
    final sections = await CatalogRepository().read(db);
    expect(sections.map((s)=>s.dishes.length),[6,1,4]);
    final dishes = sections.expand((s)=>s.dishes).toList();
    expect(dishes.where((d)=>d.promo),hasLength(2));
    for (final dish in dishes) {
      expect((await rootBundle.load(dish.photo!)).lengthInBytes,greaterThan(1000));
      expect(dish.name('kk'),isNotEmpty);
    }
    final shop = Shop(db);
    await shop.change(dishes[1].id,1);
    await shop.change(dishes[6].id,1);
    await shop.login('7000000003',Venue.code);
    expect(shop.total,2200);
    final orders = OrderRepository(db);
    final id = shop.user!['id'] as int;
    await orders.place(id,shop.rows,'Ali','');
    await db.update('products',{'price':999},where:'id=?',whereArgs:[dishes[1].id]);
    await db.delete('products',where:'id=?',whereArgs:[dishes[6].id]);
    await installMenu(db);
    expect(await db.query('products'),hasLength(10));
    expect((await CatalogRepository().read(db)).first.dishes[1].price,999);
    expect((await orders.history(id)).single['total'],2200);
  });

  test('Upgrade keeps existing categories and prices', () async {
    final db = await openStore(databaseFactoryFfi,file:inMemoryDatabasePath);
    addTearDown(db.close);
    final group = await db.insert('categories',{'name_ru':'Дёнеры','name_kk':'X'});
    await db.insert('products',{'name_ru':'Бренд Дёнер','name_kk':'Y',
      'category_id':group,'portion':'','price':1234});
    await installMenu(db);
    expect(await db.query('categories'),hasLength(3));
    expect(await db.query('products'),hasLength(11));
    expect((await db.query('products',where:'name_kk=?',whereArgs:['Y'])).single['price'],1234);
  });
}
