import 'dart:convert';
import 'package:flutter/services.dart';
import 'package:sqflite/sqflite.dart';

Future<void> installMenu(Database db) async {
  final source = await rootBundle.loadString('assets/menu.json');
  await db.transaction((tx) async {
    const key = 'abaya-1';
    final done = await tx.query('menu_imports',where:'id=?',whereArgs:[key]);
    if (done.isNotEmpty) return;
    await tx.insert('menu_imports', {'id':key});
    final menu = jsonDecode(source) as Map<String,dynamic>;
    final groups = <String,int>{};
    for (final category in menu['categories'] as List) {
      final existing = await tx.query('categories', columns:['id'],
        where:'trim(name_ru)=? OR trim(name_kk)=?',
        whereArgs:[category['nameRu'],category['nameKk']],limit:1);
      groups[category['id']] = existing.isEmpty
        ? await tx.insert('categories',{
            'name_ru':category['nameRu'],'name_kk':category['nameKk'],
            'position':category['sortOrder'],
          })
        : existing.first['id'] as int;
    }
    for (final item in menu['products'] as List) {
      final existing = await tx.query('products', columns:['id'],
        where:'trim(name_ru)=? OR trim(name_kk)=?',
        whereArgs:[item['nameRu'],item['nameKk']],limit:1);
      if (existing.isNotEmpty) continue;
      await tx.insert('products',{
        'category_id':groups[item['categoryId']],
        'name_ru':item['nameRu'], 'name_kk':item['nameKk'],
        'description_ru':item['descriptionRu'], 'description_kk':item['descriptionKk'],
        'price':item['price'], 'portion':item['weightGrams']==null ? '' : "${item['weightGrams']} г",
        'photo':"assets/menu/${item['id']}.webp",
        'available':item['isAvailable'] ? 1 : 0,
        'promo':item['isPromo'] ? 1 : 0,
      });
    }
  });
}
