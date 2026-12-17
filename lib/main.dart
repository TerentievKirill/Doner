import 'seed.dart';
import 'menu_store.dart';
import 'admin.dart';
import 'orders.dart';
import 'package:sqflite/sqflite.dart';
import 'database.dart';
import 'account.dart';
import 'shop.dart';
import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'l10n/app_localizations.dart';
import 'venue.dart';
import 'catalog.dart';
import 'menu.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final shop = Shop(await openStore(databaseFactory));
  await installMenu(shop.db);
  await shop.refresh();
  runApp(AbayaApp(await SharedPreferences.getInstance(), shop: shop));
}

class AbayaApp extends StatefulWidget {
  const AbayaApp(this.preferences, {this.shop, this.loader, super.key});
  final Future<List<Section>> Function()? loader;
  final Shop? shop;
  final SharedPreferences preferences;

  @override
  State<AbayaApp> createState() => _AbayaAppState();
}

class _AbayaAppState extends State<AbayaApp> {
  late String? language = widget.preferences.getString('language');
  int tab = 0;
  Shop? get shop => widget.shop;
  @override
  void initState() {
    super.initState();
    shop?.addListener(updateShop);
  }

  void updateShop() {
    setState(() {
      if (shop!.staff) tab = 1;
    });
  }

  @override
  void dispose() {
    shop?.removeListener(updateShop);
    super.dispose();
  }


  void selectLanguage(String code) {
    setState(() => language = code);
    widget.preferences.setString('language', code);
  }

  @override
  Widget build(BuildContext context) => MaterialApp(
    title: Venue.name,
    debugShowCheckedModeBanner: false,
    locale: language == null ? null : Locale(language!),
    supportedLocales: const [Locale('ru'), Locale('kk')],
    localizationsDelegates: AppLocalizations.localizationsDelegates,
    theme: ThemeData(
      useMaterial3: true,
      scaffoldBackgroundColor: const Color(0xfffffaf4),
      colorScheme: ColorScheme.fromSeed(seedColor: Venue.accent),
      navigationBarTheme: const NavigationBarThemeData(
        backgroundColor: Colors.white,
        indicatorColor: Color(0xffffddc6),
      ),
    ),
    home: Builder(builder: (context) {
      final t = AppLocalizations.of(context)!;
      final staff = shop?.staff ?? false;
      final admin = shop?.user?['role'] == 'admin';
      final tabs = admin ? [0,1,3] : staff ? [1,3] : [0,1,2,3];
      if (!tabs.contains(tab)) tab = 1;
      final titles = [admin ? t.products : t.menu, t.orders, t.cart, t.profile];
      const icons = [
        Icons.restaurant_menu_rounded,
        Icons.receipt_long_outlined,
        Icons.shopping_bag_outlined,
        Icons.person_outline_rounded,
      ];
      return Scaffold(
        floatingActionButton: tab == 0 && shop != null && shop!.rows.isNotEmpty
          ? FloatingActionButton.extended(
              onPressed: () => setState(() => tab = 2),
              icon: const Icon(Icons.shopping_bag_outlined),
              label: Text('${t.cart} · ${money(shop!.total,t.localeName)}'))
          : null,
        bottomNavigationBar: NavigationBar(
          selectedIndex: tabs.indexOf(tab),
          onDestinationSelected: (index) => setState(() => tab = tabs[index]),
          destinations: [
            for (final i in tabs)
              NavigationDestination(icon: Icon(icons[i]), label: titles[i]),
          ],
        ),
        body: SafeArea(
          child: ListView(
            key: ValueKey(tab),
            padding: const EdgeInsets.all(20),
            children: [
              Row(children: [
                const CircleAvatar(
                  backgroundColor: Venue.accent,
                  child: Icon(Venue.logo, color: Colors.white, size: 30),
                ),
                const SizedBox(width: 10),
                const Expanded(child: Text(Venue.name,
                  style: TextStyle(fontWeight: FontWeight.w900, fontSize: 21))),
                TextButton(
                  onPressed: () => selectLanguage(t.localeName == 'ru' ? 'kk' : 'ru'),
                  child: Text(t.localeName == 'ru' ? 'ҚАЗ' : 'РУС'),
                ),
              ]),
              const SizedBox(height: 24),
              if (tab == 0 && !admin) ...[
                DecoratedBox(
                  decoration: BoxDecoration(
                    borderRadius: BorderRadius.circular(26),
                    gradient: const LinearGradient(
                      colors: [Color(0xff421b18), Color(0xffae3110)],
                    ),
                  ),
                  child: Padding(
                    padding: const EdgeInsets.all(22),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      const Icon(Icons.outdoor_grill_rounded,
                        size: 58, color: Color(0xffffb572)),
                      const SizedBox(height: 18),
                      Text(t.headline, style: const TextStyle(
                        color: Colors.white, fontSize: 30, fontWeight: FontWeight.w900)),
                      Text(t.pickup, style: const TextStyle(
                        color: Color(0xffffdbc1), fontSize: 17)),
                    ]),
                  ),
                ),
                const SizedBox(height: 28),
              ],
              Text(staff && tab==1 ? (shop!.user!['role']=='admin' ? t.admin : t.employee) : titles[tab], style: const TextStyle(
                fontSize: 26, fontWeight: FontWeight.w800)),
              const SizedBox(height: 18),
              if (tab == 0 && admin)
                AdminMenu(MenuStore(shop!.db))
              else if (tab == 0)
                Menu(widget.loader ?? CatalogRepository().load, shop: shop)
              else if (tab == 2 && shop != null)
                Basket(shop!, () => setState(() => tab = 1))
              else if (tab == 1 && staff)
                OrderList.staff(OrderRepository(shop!.db), shop!.announcedOrders)
              else if (tab == 1 && !staff && shop?.user != null)
                OrderList(OrderRepository(shop!.db),shop!.user!['id'] as int)
              else if (tab == 3) ...[
                if (shop?.user != null) ...[
                  if (shop!.user!['name'] != null) Text(shop!.user!['name'] as String),
                  Text(shop!.user!['phone'] as String),
                  if (staff) Text(shop!.user!['role']=='admin' ? t.admin : t.employee),
                  OutlinedButton(onPressed: shop!.logout, child: Text(t.logout)),
                ] else if (shop != null)
                  FilledButton(onPressed: () => Navigator.push(context,
                    MaterialPageRoute(builder: (_) => Login(shop!))), child: Text(t.login)),
                const SizedBox(height: 16),
                Text(t.language),
                const SizedBox(height: 8),
                SegmentedButton<String>(
                  segments: const [
                    ButtonSegment(value: 'ru', label: Text('Русский')),
                    ButtonSegment(value: 'kk', label: Text('Қазақша')),
                  ],
                  selected: {t.localeName},
                  onSelectionChanged: (values) => selectLanguage(values.single),
                ),
                ListTile(leading: const Icon(Icons.storefront),
                  title: Text(t.pickup), subtitle: Text(t.payment)),
                for (final line in [Venue.address, Venue.hours, Venue.phone])
                  if (line.isNotEmpty) Text(line),
              ] else
                Card(
                  color: Colors.white,
                  elevation: 0,
                  child: Padding(
                    padding: const EdgeInsets.symmetric(vertical: 36, horizontal: 16),
                    child: Column(children: [
                      Icon(icons[tab], size: 44, color: Venue.accent),
                      const SizedBox(height: 14),
                      Text([t.emptyMenu, t.emptyOrders, t.emptyCart][tab],
                        textAlign: TextAlign.center,
                        style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 18)),
                    ]),
                  ),
                ),
            ],
          ),
        ),
      );
    }),
  );
}
