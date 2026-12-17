import 'dart:io';
import 'package:flutter/material.dart';
import 'package:image_picker/image_picker.dart';
import 'package:path_provider/path_provider.dart';
import 'catalog.dart';
import 'l10n/app_localizations.dart';
import 'menu.dart';
import 'menu_store.dart';

class AdminMenu extends StatefulWidget {
  const AdminMenu(this.store, {super.key});
  final MenuStore store;

  @override
  State<AdminMenu> createState() => _AdminMenuState();
}

class _AdminMenuState extends State<AdminMenu> {
  late Future<Inventory> data = widget.store.load();
  int? filter;
  bool categories = false;

  void reload() => setState(() { data = widget.store.load(); });

  Future<void> change(Future<void> Function() action) async {
    final t = AppLocalizations.of(context)!;
    try {
      await action();
      if (mounted) reload();
    } catch (error) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:
          Text(error is NonEmptyCategory ? t.notEmpty : t.menuError)));
      }
    }
  }

  Future<void> edit(List<RowData> groups, [RowData? row]) async {
    final saved = await Navigator.push<bool>(context,MaterialPageRoute(
      builder: (_) => MenuEditor(widget.store, categories, groups, row, filter)));
    if (saved == true && mounted) {
      filter = null;
      reload();
    }
  }

  Future<void> remove(RowData row) async {
    final t = AppLocalizations.of(context)!;
    final yes = await showDialog<bool>(context:context, builder:(dialog) =>
      AlertDialog(title:Text(t.deleteItem),content:Text(localized(row,'name',t.localeName)),
        actions:[
          TextButton(onPressed:()=>Navigator.pop(dialog,false),
            child:Text(MaterialLocalizations.of(dialog).cancelButtonLabel)),
          FilledButton(onPressed:()=>Navigator.pop(dialog,true),child:Text(t.remove)),
        ]));
    if (mounted && yes == true) {
      filter = null;
      await change(()=>widget.store.remove(categories,row['id'] as int));
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = AppLocalizations.of(context)!;
    final lang = t.localeName;
    return FutureBuilder<Inventory>(future:data,builder:(context,snapshot) {
      if (snapshot.hasError) return TextButton(onPressed:reload,child:Text(t.retry));
      if (!snapshot.hasData) return const Center(child:CircularProgressIndicator());
      final groups = snapshot.requireData.categories;
      final rows = categories ? groups : snapshot.requireData.products
        .where((p)=>filter == null || filter == p['category_id']).toList();
      void move(int index,int offset) {
        final ids = groups.map((r)=>r['id'] as int).toList();
        final id = ids.removeAt(index);
        ids.insert(index+offset,id);
        change(()=>widget.store.reorder(ids));
      }
      return Column(crossAxisAlignment:CrossAxisAlignment.stretch,children:[
        SegmentedButton<bool>(
          showSelectedIcon:false,
          segments:[
            ButtonSegment(value:false,label:Text(t.products)),
            ButtonSegment(value:true,label:Text(t.categories)),
          ],
          selected:{categories},
          onSelectionChanged:(value)=>setState(() {categories=value.single; filter=null;}),
        ),
        const SizedBox(height:16),
        if (groups.isEmpty && !categories)
          Padding(padding:const EdgeInsets.only(bottom:12), child:Text(t.firstCategory)),
        FilledButton.icon(
          icon:const Icon(Icons.add),
          label:Text(categories || groups.isEmpty ? t.newCategory : t.newProduct),
          onPressed:() {
            if (groups.isEmpty) setState(()=>categories=true);
            edit(groups);
          },
        ),
        if (!categories && groups.isNotEmpty) ...[
          SingleChildScrollView(scrollDirection:Axis.horizontal,child:Row(children:[
            ChoiceChip(label:Text(t.allProducts),selected:filter==null,
              onSelected:(_)=>setState(()=>filter=null)),
            for (final group in groups)
              Padding(padding:const EdgeInsets.only(left:8), child:ChoiceChip(
                label:Text(localized(group,'name',lang)),selected:filter==group['id'],
                onSelected:(_)=>setState(()=>filter=group['id'] as int))),
          ])),
          if (rows.isEmpty) Text(t.noProducts),
        ],
        for (final (index,row) in rows.indexed)
          Card(color:Colors.white,child:Padding(padding:const EdgeInsets.all(12),
            child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
              Row(children:[
                if (!categories) ...[
                  ClipRRect(borderRadius:BorderRadius.circular(10),
                    child:Photo(row['photo'] as String?,height:66,width:66)),
                  const SizedBox(width:12),
                ],
                Expanded(child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
                  Text(localized(row,'name',lang),style:Theme.of(context).textTheme.titleMedium),
                  if (!categories) Text(money(row['price'] as int,lang)),
                ])),
              ]),
              Wrap(crossAxisAlignment:WrapCrossAlignment.center,children:[
                if (categories) ...[
                  IconButton(tooltip:t.moveUp,icon:const Icon(Icons.arrow_upward),
                    onPressed:index==0 ? null : ()=>move(index,-1)),
                  IconButton(tooltip:t.moveDown,icon:const Icon(Icons.arrow_downward),
                    onPressed:index==groups.length-1 ? null : ()=>move(index,1)),
                ] else ...[
                  Text(row['available']==1 ? t.available : t.unavailable),
                  Switch(value:row['available']==1,
                    onChanged:(value)=>change(()=>widget.store.toggle(row['id'] as int,value))),
                ],
                IconButton(tooltip:t.edit,icon:const Icon(Icons.edit_outlined),
                  onPressed:()=>edit(groups,row)),
                IconButton(tooltip:t.remove,icon:const Icon(Icons.delete_outline),
                  onPressed:()=>remove(row)),
              ]),
            ]),
          )),
      ]);
    });
  }
}

class MenuEditor extends StatefulWidget {
  const MenuEditor(this.store,this.category,this.groups,this.row,this.filter,{super.key});
  final MenuStore store;
  final bool category;
  final List<RowData> groups;
  final RowData? row;
  final int? filter;

  @override
  State<MenuEditor> createState() => _MenuEditorState();
}

class _MenuEditorState extends State<MenuEditor> {
  final form = GlobalKey<FormState>();
  final values = <String,Object?>{};
  late int? group = (widget.row?['category_id'] as int?) ?? widget.filter ??
      (widget.groups.firstOrNull?['id'] as int?);
  late bool available = widget.row?['available'] != 0;
  late bool promo = widget.row?['promo'] == 1;
  String? picked;
  bool busy = false;

  Future<void> pick() async {
    try {
      final photo = await ImagePicker().pickImage(source:ImageSource.gallery,
          maxWidth:1600,maxHeight:1600,imageQuality:88,requestFullMetadata:false);
      if (mounted && photo != null) setState(()=>picked=photo.path);
    } catch (_) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content:Text(AppLocalizations.of(context)!.photoError)));
    }
  }

  Future<void> save() async {
    if (busy || !form.currentState!.validate()) return;
    form.currentState!.save();
    setState(()=>busy=true);
    File? copied;
    try {
      if (!widget.category) {
        values['available'] = available ? 1 : 0;
        values['promo'] = promo ? 1 : 0;
        values['category_id'] = group;
        if (picked != null) {
          copied = await storePhoto(File(picked!),await getApplicationDocumentsDirectory());
          values['photo'] = copied.path;
        }
      }
      await widget.store.save(widget.category,widget.row?['id'] as int?,values);
    } catch (_) {
      if (mounted) {
        setState(()=>busy=false);
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content:Text(AppLocalizations.of(context)!.menuError)));
      }
      if (copied != null && await copied.exists()) await copied.delete();
      return;
    }
    if (mounted) Navigator.pop(context,true);
  }

  @override
  Widget build(BuildContext context) {
    final t = AppLocalizations.of(context)!;
    Widget field(String key,String label) {
      final price = key=='price';
      return Padding(padding:const EdgeInsets.only(bottom:14),child:TextFormField(
        initialValue:widget.row?[key]?.toString(),
        decoration:InputDecoration(labelText:label,border:const OutlineInputBorder()),
        keyboardType:price ? TextInputType.number : TextInputType.multiline,
        maxLines:key.startsWith('description') ? 3 : 1,
        validator:(raw) {
          final text = raw?.trim() ?? '';
          if (key != 'portion' && text.isEmpty) return t.requiredField;
          if (price && (!RegExp(r'^[0-9]+$').hasMatch(text) ||
              (int.tryParse(text) ?? 0)<=0)) return t.invalidPrice;
          return null;
        },
        onSaved:(raw)=>values[key]=price ? int.parse(raw!.trim()) : raw!.trim(),
      ));
    }
    return Scaffold(
      appBar:AppBar(title:Text(widget.row!=null ? t.edit :
        widget.category ? t.newCategory : t.newProduct)),
      body:SafeArea(child:SingleChildScrollView(padding:const EdgeInsets.all(18),
        child:Form(key:form,child:Column(crossAxisAlignment:CrossAxisAlignment.stretch,children:[
          if (!widget.category) ...[
            ClipRRect(borderRadius:BorderRadius.circular(16),
              child:Photo(picked ?? widget.row?['photo'] as String?,height:160)),
            TextButton.icon(onPressed:busy ? null : pick,
              icon:const Icon(Icons.photo_library_outlined),label:Text(t.photo)),
            DropdownButtonFormField<int>(
              isExpanded:true,initialValue:group,
              decoration:InputDecoration(labelText:t.category),
              items:[for (final g in widget.groups)
                DropdownMenuItem(value:g['id'] as int,
                  child:Text(localized(g,'name',t.localeName),overflow:TextOverflow.ellipsis))],
              onChanged:(value)=>group=value,
            ),
            const SizedBox(height:16),
          ],
          field('name_ru','${t.titleField} · RU'),
          field('name_kk','${t.titleField} · KK'),
          if (!widget.category) ...[
            field('description_ru','${t.composition} · RU'),
            field('description_kk','${t.composition} · KK'),
            field('portion',t.portion),
            field('price',t.price),
            SwitchListTile(title:Text(t.promo),value:promo,
              onChanged:(value)=>setState(()=>promo=value)),
            SwitchListTile(title:Text(t.available),value:available,
              onChanged:(value)=>setState(()=>available=value)),
          ],
          FilledButton(onPressed:busy ? null : save,child:Text(t.save)),
        ])),
      )),
    );
  }
}
