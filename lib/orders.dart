import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import 'package:sqflite/sqflite.dart';
import 'catalog.dart';
import 'l10n/app_localizations.dart';
import 'menu.dart';

class CartChanged implements Exception {}

class OrderRepository {
  final Database db;
  OrderRepository(this.db);

  Future<String> place(int customer, List<RowData> expected, String name, String comment) {
    if (name.trim().isEmpty) throw ArgumentError('name');
    return db.transaction((tx) async {
      final users = await tx.rawQuery(
        "SELECT u.* FROM users u JOIN session s ON s.user_id=u.id WHERE u.id=? AND u.role='customer'",
        [customer]);
      if (users.isEmpty) throw CartChanged();
      final owner = 'user:$customer';
      final lines = await tx.rawQuery('''
        SELECT c.product_id,c.quantity,p.* FROM cart_items c
        LEFT JOIN products p ON p.id=c.product_id WHERE c.owner=? ORDER BY c.id
        ''',[owner]);
      if (lines.isEmpty || lines.length != expected.length) throw CartChanged();
      var total = 0;
      for (var i = 0; i < lines.length; i++) {
        final row = lines[i];
        if (row['available'] != 1 ||
            ['product_id','quantity','price','name_ru','name_kk','portion'].any(
              (key) => row[key] != expected[i][key])) {
          throw CartChanged();
        }
        total += (row['price'] as int) * (row['quantity'] as int);
      }
      final next = Sqflite.firstIntValue(
        await tx.rawQuery('SELECT COALESCE(MAX(id),0)+1 FROM orders'))!;
      final number = next.toString().padLeft(5,'0');
      await tx.insert('orders',{
        'id':next,'number':number,'user_id':customer,'customer_name':name.trim(),
        'phone':users.single['phone'],'created_at':DateTime.now().millisecondsSinceEpoch,
        'total':total,'comment':comment.trim(),
      });
      for (final row in lines) {
        await tx.insert('order_items',{
          'order_id':next,'product_id':row['product_id'],
          'name_ru':row['name_ru'],'name_kk':row['name_kk'],
          'quantity':row['quantity'],'unit_price':row['price'],
          'total':(row['price'] as int)*(row['quantity'] as int),
        });
      }
      await tx.update('users',{'name':name.trim()},where:'id=?',whereArgs:[customer]);
      await tx.delete('cart_items',where:'owner=?',whereArgs:[owner]);
      return number;
    });
  }

  Future<List<RowData>> history(int customer) => db.transaction((tx) async {
    final orders = await tx.rawQuery('''
      SELECT o.* FROM orders o JOIN session s ON s.user_id=o.user_id
      WHERE o.user_id=? ORDER BY o.id DESC''',[customer]);
    return [
      for (final order in orders)
        {...order, 'items':await tx.query('order_items',
          where:'order_id=?',whereArgs:[order['id']],orderBy:'id')},
    ];
  });
}

class MyOrders extends StatefulWidget {
  final OrderRepository repository;
  final int customer;
  const MyOrders(this.repository,this.customer,{super.key});
  @override
  State<MyOrders> createState() => _MyOrdersState();
}

class _MyOrdersState extends State<MyOrders> {
  late Future<List<RowData>> data = widget.repository.history(widget.customer);

  @override
  Widget build(BuildContext context) {
    final t = AppLocalizations.of(context)!;
    final lang = t.localeName;
    final statuses = {
      'new':t.fresh,'accepted':t.accepted,'ready':t.ready,
      'completed':t.completed,'cancelled':t.cancelled,
    };
    return FutureBuilder<List<RowData>>(
      future:data,
      builder:(context,snapshot) {
        if (snapshot.hasError) {
          return TextButton(onPressed:()=>setState(() {
            data = widget.repository.history(widget.customer);
          }),child:Text(t.retry));
        }
        if (!snapshot.hasData) return const Center(child:CircularProgressIndicator());
        if (snapshot.requireData.isEmpty) return Center(child:Text(t.emptyOrders));
        final groups = <String,List<RowData>>{t.active:[], t.history:[]};
        for (final order in snapshot.requireData) {
          final done = ['completed','cancelled'].contains(order['status']);
          groups[done ? t.history : t.active]!.add(order);
        }
        return Column(crossAxisAlignment:CrossAxisAlignment.stretch,children:[
          for (final group in groups.entries)
            if (group.value.isNotEmpty) ...[
              Padding(padding:const EdgeInsets.symmetric(vertical:12),
                child:Text(group.key,style:Theme.of(context).textTheme.titleLarge)),
              for (final order in group.value)
                Card(child:Padding(padding:const EdgeInsets.all(16),
                  child:Column(crossAxisAlignment:CrossAxisAlignment.start, children:[
                    Text("№ ${order['number']} · ${statuses[order['status']]}",
                      style:Theme.of(context).textTheme.titleMedium),
                    Text(DateFormat('dd.MM.yyyy HH:mm').format(
                      DateTime.fromMillisecondsSinceEpoch(order['created_at'] as int))),
                    const Divider(),
                    for (final item in order['items'] as List<RowData>)
                      Text("${localized(item,'name',lang)} × ${item['quantity']} · ${money(item['total'] as int,lang)}"),
                    const SizedBox(height:12),
                    Text("${t.total}  ${money(order['total'] as int,lang)}",
                      style:Theme.of(context).textTheme.titleMedium),
                  ]),
                )),
            ],
        ]);
      },
    );
  }
}
