import 'package:flutter/services.dart';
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

  static const nextStatus = {
    'new':'accepted', 'accepted':'ready', 'ready':'completed',
  };

  static const staffSession = '''
    EXISTS (SELECT 1 FROM session s JOIN users u ON s.user_id=u.id
            WHERE u.role IN ('employee','admin'))''';

  Future<bool> transition(int id, String current, String target) async {
    if (!nextStatus.containsKey(current) ||
        (target != 'cancelled' && target != nextStatus[current])) return false;
    final changed = await db.update('orders', {'status':target},
      where:'id=? AND status=? AND $staffSession', whereArgs:[id,current]);
    return changed == 1;
  }

  Future<List<RowData>> history(int customer) => _read(customer);
  Future<List<RowData>> queue() => _read(null);

  Future<List<RowData>> _read(int? customer) => db.transaction((tx) async {
    final orders = customer == null
      ? await tx.rawQuery('''SELECT * FROM orders WHERE $staffSession
          ORDER BY (status='new') DESC, id DESC''')
      : await tx.rawQuery('''
          SELECT o.* FROM orders o JOIN session s ON s.user_id=o.user_id
          WHERE o.user_id=? ORDER BY o.id DESC''',[customer]);
    return [
      for (final order in orders)
        {...order, 'items':await tx.query('order_items',
          where:'order_id=?',whereArgs:[order['id']],orderBy:'id')},
    ];
  });
}

class OrderList extends StatefulWidget {
  final OrderRepository repository;
  final int? customer;
  final Set<int>? announced;
  const OrderList(this.repository, int id, {super.key})
    : customer = id, announced = null;
  const OrderList.staff(this.repository, Set<int> seen, {super.key})
    : customer = null, announced = seen;
  @override
  State<OrderList> createState() => _OrderListState();
}

class _OrderListState extends State<OrderList> {
  bool get staff => widget.customer == null;
  bool busy = false;
  late Future<List<RowData>> data = load();

  Future<List<RowData>> load() async {
    if (!staff) return widget.repository.history(widget.customer!);
    final rows = await widget.repository.queue();
    if (!mounted) return rows;
    final fresh = rows.where((r) => r['status']=='new')
        .map((r) => r['id'] as int).toSet();
    if (fresh.difference(widget.announced!).isNotEmpty) {
      widget.announced!.addAll(fresh);
      SystemSound.play(SystemSoundType.click);
    }
    return rows;
  }

  void reload() => setState(() { data = load(); });

  Future<void> change(RowData row, String target) async {
    if (busy) return;
    final t = AppLocalizations.of(context)!;
    if (target == 'cancelled') {
      final confirmed = await showDialog<bool>(context:context, builder:(dialog) =>
        AlertDialog(
          title:Text("${t.cancelQuestion} ${row['number']}"),
          actions:[
            TextButton(onPressed:()=>Navigator.pop(dialog,false),child:Text(t.keepOrder)),
            FilledButton(onPressed:()=>Navigator.pop(dialog,true),child:Text(t.cancelOrder)),
          ],
        ));
      if (!mounted || confirmed != true) return;
    }
    setState(() => busy = true);
    bool updated;
    try {
      updated = await widget.repository.transition(
        row['id'] as int, row['status'] as String, target);
    } on DatabaseException {
      updated = false;
    }
    if (!mounted) return;
    if (!updated) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:Text(t.statusError)));
    }
    setState(() {
      busy = false;
      data = load();
    });
  }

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
          return TextButton(onPressed:reload,child:Text(t.retry));
        }
        if (snapshot.connectionState != ConnectionState.done) return const Center(child:CircularProgressIndicator());
        if (!staff && snapshot.requireData.isEmpty) return Center(child:Text(t.emptyOrders));
        final groups = <String,List<RowData>>{t.active:[], t.history:[]};
        for (final order in snapshot.requireData) {
          final done = ['completed','cancelled'].contains(order['status']);
          groups[done ? t.history : t.active]!.add(order);
        }
        return Column(crossAxisAlignment:CrossAxisAlignment.stretch,children:[
          if (staff) ...[
            ListTile(
              tileColor:const Color(0xffffe6cf),
              shape:RoundedRectangleBorder(borderRadius:BorderRadius.circular(18)),
              leading:const Icon(Icons.notifications_active_outlined),
              title:Text(t.newOrders),
              subtitle:Text(snapshot.requireData.where((r)=>r['status']=='new').length.toString(),
                style:Theme.of(context).textTheme.headlineSmall),
              trailing:IconButton(tooltip:t.refreshOrders, icon:const Icon(Icons.refresh),
                onPressed:busy ? null : reload),
            ),
            if (snapshot.requireData.isEmpty)
              Padding(padding:const EdgeInsets.all(28),child:Center(child:Text(t.emptyOrders))),
          ],
          for (final group in groups.entries)
            if (group.value.isNotEmpty) ...[
              Padding(padding:const EdgeInsets.symmetric(vertical:12),
                child:Text(group.key,style:Theme.of(context).textTheme.titleLarge)),
              for (final order in group.value)
                Card(
                  color:staff && order['status']=='new' ? const Color(0xffffedda) : Colors.white,
                  child:Padding(padding:const EdgeInsets.all(16),
                  child:Column(crossAxisAlignment:CrossAxisAlignment.start, children:[
                    Text("№ ${order['number']} · ${statuses[order['status']]}",
                      style:Theme.of(context).textTheme.titleMedium),
                    Text(DateFormat('dd.MM.yyyy HH:mm').format(
                      DateTime.fromMillisecondsSinceEpoch(order['created_at'] as int))),
                    if (staff) ...[
                      const SizedBox(height:10),
                      Text(order['customer_name'] as String,style:Theme.of(context).textTheme.titleMedium),
                      SelectableText(order['phone'] as String),
                      if ((order['comment'] as String? ?? '').isNotEmpty)
                        Text("${t.comment} · ${order['comment']}"),
                    ],
                    const Divider(),
                    for (final item in order['items'] as List<RowData>)
                      Text("${localized(item,'name',lang)} × ${item['quantity']} · ${money(item['total'] as int,lang)}"),
                    const SizedBox(height:12),
                    Text("${t.total}  ${money(order['total'] as int,lang)}",
                      style:Theme.of(context).textTheme.titleMedium),
                    if (staff && OrderRepository.nextStatus.containsKey(order['status'])) ...[
                      const SizedBox(height:12),
                      Wrap(spacing:8,children:[
                        FilledButton(
                          onPressed:busy ? null : ()=>change(order,OrderRepository.nextStatus[order['status']]!),
                          child:Text({'new':t.takeOrder,'accepted':t.markReady,'ready':t.handOver}[order['status']]!)),
                        TextButton(onPressed:busy ? null : ()=>change(order,'cancelled'),
                          child:Text(t.cancelOrder)),
                      ]),
                    ],
                  ]),
                )),
            ],
        ]);
      },
    );
  }
}
