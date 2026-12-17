import 'package:flutter/foundation.dart';
import 'package:sqflite/sqflite.dart';
import 'catalog.dart';
import 'venue.dart';

String? normalize(String raw) {
  final digits = raw.replaceAll(RegExp('[^0-9]'), '');
  if (digits.length == 10) return '+7$digits';
  if (digits.length == 11 && '78'.contains(digits[0])) {
    return '+7${digits.substring(1)}';
  }
  return null;
}

class AuthRepository {
  final Database db;
  AuthRepository(this.db);

  Future<RowData?> current() async {
    final rows = await db.rawQuery('SELECT u.* FROM users u JOIN session s ON u.id=s.user_id');
    return rows.firstOrNull;
  }

  Future<bool> login(String raw, String code) async {
    final phone = normalize(raw);
    if (phone == null || code != Venue.code) return false;
    final role = phone == Venue.admin ? 'admin' :
        phone == Venue.employee ? 'employee' : 'customer';
    await db.transaction((tx) async {
      await tx.insert('users', {'phone':phone, 'role':role},
          conflictAlgorithm: ConflictAlgorithm.ignore);
      final id = (await tx.query('users', where:'phone=?', whereArgs:[phone])).single['id'];
      await tx.insert('session', {'id':1,'user_id':id},
          conflictAlgorithm: ConflictAlgorithm.replace);
      if (role == 'customer') {
        for (final row in await tx.query('cart_items', where:"owner='guest'")) {
          await CartRepository.increment(tx, 'user:$id', row['product_id'] as int,
              row['quantity'] as int);
        }
        await tx.delete('cart_items', where:"owner='guest'");
      }
    });
    return true;
  }
}

class CartRepository {
  final Database db;
  CartRepository(this.db);

  static Future<void> increment(DatabaseExecutor tx, String owner, int id, int qty) async {
    if (qty <= 0) throw ArgumentError.value(qty);
    final changed = await tx.rawUpdate(
      'UPDATE cart_items SET quantity=quantity+? WHERE owner=? AND product_id=?',
      [qty,owner,id]);
    if (changed == 0) {
      await tx.insert('cart_items', {'owner':owner,'product_id':id,'quantity':qty});
    }
  }

  Future<List<RowData>> items(String owner) => db.rawQuery(
    '''SELECT c.quantity,c.product_id,p.* FROM cart_items c
       LEFT JOIN products p ON p.id=c.product_id WHERE owner=? ORDER BY c.id''',[owner]);

  Future<void> change(String owner, int id, int delta) => db.transaction((tx) async {
    if (delta > 0) {
      await increment(tx, owner, id, delta);
    } else {
      final where = 'owner=? AND product_id=?';
      if (delta == 0 || await tx.rawUpdate(
        'UPDATE cart_items SET quantity=quantity-1 WHERE $where AND quantity>1',
        [owner,id]) == 0) {
        await tx.delete('cart_items',where:where,whereArgs:[owner,id]);
      }
    }
  });
}

class Shop extends ChangeNotifier {
  final Database db;
  Shop(this.db);
  RowData? user;
  final announcedOrders = <int>{};
  List<RowData> rows = [];
  bool get staff => user != null && user!['role'] != 'customer';
  String get owner => user == null ? 'guest' : "user:${user!['id']}";
  int get total => rows.where((r) => r['available']==1).fold<int>(
    0, (sum,r) => sum+(r['price'] as int)*(r['quantity'] as int));

  Future<void> refresh() async {
    user = await AuthRepository(db).current();
    rows = staff ? [] : await CartRepository(db).items(owner);
    notifyListeners();
  }

  Future<bool> login(String phone, String code) async {
    if (!await AuthRepository(db).login(phone,code)) return false;
    await refresh();
    return true;
  }

  Future<void> logout() async {
    await db.delete('session');
    announcedOrders.clear();
    await refresh();
  }

  Future<void> change(int id, int delta) async {
    if (staff) return;
    await CartRepository(db).change(owner,id,delta);
    await refresh();
  }
}
