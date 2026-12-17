import 'shop.dart';
import 'dart:io';
import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import 'catalog.dart';
import 'l10n/app_localizations.dart';
import 'venue.dart';

String money(int amount, String language) =>
    '${NumberFormat.decimalPattern(language).format(amount)} ₸';

class Menu extends StatefulWidget {
  const Menu(this.load, {this.shop, super.key});
  final Shop? shop;
  final Future<List<Section>> Function() load;

  @override
  State<Menu> createState() => _MenuState();
}

class _MenuState extends State<Menu> {
  late Future<List<Section>> data = widget.load();

  @override
  Widget build(BuildContext context) {
    final t = AppLocalizations.of(context)!;
    final lang = t.localeName;
    return FutureBuilder<List<Section>>(
      future: data,
      builder: (context, snapshot) {
        if (snapshot.hasError) {
          return Column(children: [
            Text(t.loadFailed),
            TextButton(onPressed: () => setState(() { data = widget.load(); }),
              child: Text(t.retry)),
          ]);
        }
        if (!snapshot.hasData) return const Center(child: CircularProgressIndicator());
        final sections = snapshot.requireData;
        if (sections.isEmpty) {
          return Card(
            elevation: 0, color: Colors.white,
            child: Padding(
              padding: const EdgeInsets.symmetric(vertical: 36, horizontal: 16),
              child: Column(children: [
                const Icon(Icons.restaurant_menu_rounded, size: 44, color: Venue.accent),
                const SizedBox(height: 14),
                Text(t.emptyMenu, textAlign: TextAlign.center,
                  style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 18)),
                const SizedBox(height: 8),
                Text(t.emptyHint, textAlign: TextAlign.center),
              ]),
            ),
          );
        }
        final anchors = {for (final section in sections) section: GlobalKey()};
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Row(children: [
              for (final section in sections)
                Padding(
                  padding: const EdgeInsets.only(right: 8),
                  child: ActionChip(
                    label: Text(section.name(lang)),
                    onPressed: () {
                      final target = anchors[section]?.currentContext;
                      if (target != null) {
                        Scrollable.ensureVisible(target,
                          duration: const Duration(milliseconds: 320), curve: Curves.easeOut);
                      }
                    },
                  ),
                ),
            ]),
          ),
          for (final section in sections) ...[
            Padding(
              key: anchors[section],
              padding: const EdgeInsets.symmetric(vertical: 16),
              child: Text(section.name(lang), style: Theme.of(context).textTheme.titleLarge),
            ),
            for (final dish in section.dishes)
              Card(
                color: Colors.white, elevation: 0, clipBehavior: Clip.antiAlias,
                child: InkWell(
                  onTap: () => showModalBottomSheet<void>(
                    context: context, isScrollControlled: true, useSafeArea: true,
                    showDragHandle: true, builder: (_) => Details(dish, shop: widget.shop)),
                  child: Row(children: [
                    Photo(dish.photo, width: 96, height: 120),
                    Expanded(child: Padding(
                      padding: const EdgeInsets.all(12),
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        if (dish.promo) Text(t.promo, style:const TextStyle(
                          color:Venue.accent,fontWeight:FontWeight.bold)),
                        Text(dish.name(lang), style: Theme.of(context).textTheme.titleMedium),
                        Text(dish.description(lang), maxLines: 2, overflow: TextOverflow.ellipsis),
                        const SizedBox(height: 8),
                        Text(money(dish.price, lang), style: const TextStyle(
                          color: Venue.accent, fontWeight: FontWeight.bold)),
                        if (widget.shop != null)
                          TextButton.icon(icon: const Icon(Icons.add), label: Text(t.add),
                            onPressed: () async {
                              await widget.shop!.change(dish.id,1);
                              if (context.mounted) {
                                ScaffoldMessenger.of(context)..hideCurrentSnackBar()
                                  ..showSnackBar(SnackBar(content:Text(t.added)));
                              }
                            }),
                      ]),
                    )),
                  ]),
                ),
              ),
          ],
          const SizedBox(height: 84),
        ]);
      },
    );
  }
}

class Photo extends StatelessWidget {
  const Photo(this.path, {required this.height, this.width = double.infinity, super.key});
  final String? path;
  final double height;
  final double width;

  @override
  Widget build(BuildContext context) {
    const fallback = ColoredBox(color: Color(0xffffe6cf),
      child: Center(child: Icon(Venue.logo, size: 42, color: Venue.accent)));
    return SizedBox(width: width, height: height,
      child: path == null || path!.isEmpty ? fallback :
        path!.startsWith('assets/menu/')
          ? ColoredBox(color:const Color(0xfffcf6ee), child:Image.asset(path!,
              fit:BoxFit.contain, errorBuilder:(_, error, stack) => fallback))
          : Image.file(
        File(path!), fit: BoxFit.cover, cacheWidth: 900,
        errorBuilder: (_, error, stack) => fallback));
  }
}

class Details extends StatefulWidget {
  const Details(this.dish, {this.shop, super.key});
  final Shop? shop;
  final Dish dish;

  @override
  State<Details> createState() => _DetailsState();
}

class _DetailsState extends State<Details> {
  int count = 1;
  bool busy = false;

  @override
  Widget build(BuildContext context) {
    final dish = widget.dish;
    final t = AppLocalizations.of(context)!;
    final lang = t.localeName;
    return SafeArea(child: SingleChildScrollView(
      padding: const EdgeInsets.all(20),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        ClipRRect(borderRadius: BorderRadius.circular(18),
          child: Photo(dish.photo, height: 220)),
        const SizedBox(height: 16),
        Text(dish.name(lang), style: Theme.of(context).textTheme.headlineSmall),
        if (dish.portion.isNotEmpty) Text(dish.portion),
        const SizedBox(height: 12),
        Text(dish.description(lang)),
        const SizedBox(height: 16),
        Wrap(crossAxisAlignment: WrapCrossAlignment.center, spacing: 10, children: [
          IconButton.filledTonal(tooltip: t.less, icon: const Icon(Icons.remove),
            onPressed: count == 1 ? null : () => setState(() => count--)),
          Text('$count'),
          IconButton.filledTonal(tooltip: t.more, icon: const Icon(Icons.add),
            onPressed: () => setState(() => count++)),
          Text(money(count * dish.price, lang), style: Theme.of(context).textTheme.titleLarge),
        ]),
        if (widget.shop != null)
          FilledButton(onPressed: busy ? null : () async {
            setState(() => busy = true);
            await widget.shop!.change(dish.id,count);
            if (!context.mounted) return;
            ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(t.added)));
            Navigator.pop(context);
          }, child: Text(t.add)),
      ]),
    ));
  }
}
