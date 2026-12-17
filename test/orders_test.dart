import 'package:flutter_test/flutter_test.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:shashlyk/orders.dart';
import 'package:shashlyk/database.dart';
import 'package:shashlyk/shop.dart';
import 'package:shashlyk/venue.dart';

void main() {
  late Database db;
  late Shop shop;
  late OrderRepository orders;
  late int id;
  setUp(() async {
    sqfliteFfiInit();
    db = await openStore(databaseFactoryFfi,file:inMemoryDatabasePath);
    await db.insert('categories',{'name_ru':'A','name_kk':'A'});
    for (final price in [500,700]) {
      await db.insert('products',{
        'category_id':1,'name_ru':'B','name_kk':'Б','price':price,'portion':'100',
      });
    }
    shop = Shop(db);
    orders = OrderRepository(db);
    await shop.login('7000000003',Venue.code);
    id = shop.user!['id'] as int;
    await shop.change(1,2);
    await shop.change(2,1);
  });
  tearDown(() => db.close());

  Future<String> place() => orders.place(id,shop.rows,'  Ali  ','  Test  ');

  test('Changed price or unavailable dish blocks confirmation', () async {
    await db.update('products',{'price':800});
    await expectLater(place(),throwsA(isA<CartChanged>()));
    await shop.refresh();
    expect(shop.total,2400);
    await db.update('products',{'available':0});
    await expectLater(place(),throwsA(isA<CartChanged>()));
    expect(await orders.history(id),isEmpty);
    expect(await db.query('cart_items'),hasLength(2));
  });

  test('Second line failure rolls back header and first line', () async {
    await db.execute("""CREATE TRIGGER fail BEFORE INSERT ON order_items
      WHEN NEW.product_id=2 BEGIN SELECT RAISE(ABORT,'test'); END""");
    await expectLater(place(),throwsA(isA<DatabaseException>()));
    expect(await orders.history(id),isEmpty);
    expect(await db.query('order_items'),isEmpty);
    expect(await db.query('cart_items'),hasLength(2));
  });

  test('Concurrent submissions, snapshots and private history', () async {
    final results = await Future.wait(List.generate(2, (_) async {
      try {
        return await place();
      } on CartChanged {
        return null;
      }
    }));
    expect(results.whereType<String>().single,'00001');
    await shop.refresh();
    expect(shop.rows,isEmpty);
    expect(shop.user!['name'],'Ali');
    await db.delete('products');
    final order = (await orders.history(id)).single;
    expect(order['total'],1700);
    expect(order['status'],'new');
    expect(order['comment'],'Test');
    final lines = order['items'] as List;
    expect(lines.first['name_kk'],'Б');
    expect(lines.first['unit_price'],500);
    expect(lines.first['quantity'],2);
    await shop.logout();
    await shop.login('7000000004',Venue.code);
    expect(await orders.history(id),isEmpty);
    expect(await orders.history(shop.user!['id'] as int),isEmpty);
    await db.update('orders',{'status':'ready'});
    await shop.logout();
    await shop.login('7000000003',Venue.code);
    expect((await orders.history(id)).single['status'],'ready');
  });

  test('Customer, employee and admin share a single order', () async {
    final number = await place();
    final key = (await orders.history(id)).single['id'] as int;
    expect(await orders.queue(),isEmpty);
    expect(await orders.transition(key,'new','accepted'),isFalse);
    await shop.logout();
    await shop.login(Venue.employee,Venue.code);
    final order = (await orders.queue()).single;
    expect(order['number'],number);
    expect(order['phone'],'+77000000003');
    expect(order['items'],hasLength(2));
    expect(await orders.transition(key,'new','ready'),isFalse);
    expect(await orders.transition(key,'new','accepted'),isTrue);
    expect(await orders.transition(key,'new','cancelled'),isFalse);
    expect(await orders.transition(key,'accepted','ready'),isTrue);
    await shop.logout();
    await shop.login('7000000003',Venue.code);
    expect((await orders.history(id)).single['status'],'ready');
    await shop.logout();
    await shop.login(Venue.admin,Venue.code);
    expect((await orders.queue()).single['status'],'ready');
    expect(await orders.transition(key,'ready','completed'),isTrue);
    expect(await orders.transition(key,'completed','cancelled'),isFalse);
    await shop.logout();
    await shop.login('7000000003',Venue.code);
    expect((await orders.history(id)).single['status'],'completed');
  });

  test('Cancellation is final', () async {
    await place();
    await shop.logout();
    await shop.login(Venue.employee,Venue.code);
    final key = (await orders.queue()).single['id'] as int;
    expect(await orders.transition(key,'new','cancelled'),isTrue);
    expect(await orders.transition(key,'cancelled','accepted'),isFalse);
    expect((await orders.queue()).single['status'],'cancelled');
  });
}
