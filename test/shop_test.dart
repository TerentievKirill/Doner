import 'package:flutter_test/flutter_test.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:shashlyk/database.dart';
import 'package:shashlyk/shop.dart';
import 'package:shashlyk/venue.dart';

void main() {
  test('Login, isolated carts, guest merge, roles and availability', () async {
    sqfliteFfiInit();
    final db = await openStore(databaseFactoryFfi,file:inMemoryDatabasePath);
    addTearDown(db.close);
    await db.insert('categories',{'name_ru':'A','name_kk':'A'});
    await db.insert('products',{
      'category_id':1,'name_ru':'B','name_kk':'B','price':500,'portion':'100',
    });
    final shop = Shop(db);
    await shop.refresh();
    await shop.change(1,2);
    expect(await shop.login('123','123456'),isFalse);
    expect(await shop.login('+7 (700) 000-00-03','000000'),isFalse);
    expect(shop.user,isNull);
    expect(await shop.login('+7 (700) 000-00-03',Venue.code),isTrue);
    expect(shop.total,1000);
    final restored = Shop(db);
    await restored.refresh();
    expect(restored.user!['phone'],'+77000000003');
    await shop.logout();
    expect(shop.rows,isEmpty);
    await shop.change(1,1);
    await shop.login(Venue.employee, Venue.code);
    expect(shop.user!['role'],'employee');
    expect(shop.rows,isEmpty);
    await shop.logout();
    await shop.login(Venue.admin, Venue.code);
    expect(shop.user!['role'],'admin');
    await shop.logout();
    expect(shop.total,500);
    await shop.login('87000000003', Venue.code);
    expect(shop.total,1500);
    await shop.logout();
    await shop.login('7000000004', Venue.code);
    expect(shop.rows,isEmpty);
    await shop.logout();
    await shop.login('7000000003', Venue.code);
    expect(shop.total,1500);
    await shop.change(1,-1);
    expect(shop.total,1000);
    await db.update('products',{'price':700});
    await shop.refresh();
    expect(shop.total,1400);
    await db.delete('products');
    await shop.refresh();
    expect(shop.total,0);
    expect(shop.rows.single['available'],isNull);
    await shop.change(1,0);
    expect(shop.rows,isEmpty);
  });
}
