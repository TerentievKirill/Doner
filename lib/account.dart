import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'catalog.dart';
import 'menu.dart';
import 'shop.dart';
import 'l10n/app_localizations.dart';

String mask(String digits) {
  var result = '';
  for (int i = 0; i < digits.length; i++) {
    result += switch (i) {0 => '(', 3 => ') ', 6 || 8 => '-', _ => ''};
    result += digits[i];
  }
  return result;
}

class Login extends StatefulWidget {
  const Login(this.shop, {super.key});
  final Shop shop;
  @override
  State<Login> createState() => _LoginState();
}

class _LoginState extends State<Login> {
  final phone = TextEditingController();
  final sms = TextEditingController();
  bool sent = false, invalid = false, busy = false;
  int seconds = 0;
  Timer? timer;

  @override
  void dispose() {
    timer?.cancel();
    phone.dispose();
    sms.dispose();
    super.dispose();
  }

  void send() {
    if (normalize(phone.text) == null) {
      setState(() => invalid = true);
      return;
    }
    timer?.cancel();
    sms.clear();
    setState(() {
      sent = true;
      invalid = false;
      seconds = 30;
    });
    timer = Timer.periodic(const Duration(seconds:1), (timer) {
      setState(() => seconds--);
      if (seconds == 0) timer.cancel();
    });
  }

  Future<void> submit() async {
    setState(() => busy = true);
    final ok = await widget.shop.login(phone.text,sms.text);
    if (!mounted) return;
    if (ok) {
      Navigator.pop(context,true);
    } else {
      setState(() {busy = false; invalid = true;});
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = AppLocalizations.of(context)!;
    return Scaffold(
      appBar: AppBar(title: Text(t.login)),
      body: ListView(padding: const EdgeInsets.all(24), children: [
        if (!sent) ...[
          TextField(controller:phone, autofocus:true, keyboardType:TextInputType.phone,
            decoration: InputDecoration(labelText:t.phone, prefixText:'+7 ',
              hintText:'(XXX) XXX-XX-XX', errorText: invalid ? t.invalid : null),
            inputFormatters: [TextInputFormatter.withFunction((old,value) {
              var digits = value.text.replaceAll(RegExp('[^0-9]'),'');
              if (digits.length == 11 && normalize(digits) != null) digits = digits.substring(1);
              if (digits.length > 10) return old;
              final text = mask(digits);
              return TextEditingValue(text:text, selection:TextSelection.collapsed(offset:text.length));
            })]),
          const SizedBox(height:20),
          FilledButton(onPressed:send, child:Text(t.sendCode)),
        ] else ...[
          Text('+7 ${phone.text}'),
          TextField(controller:sms, autofocus:true, keyboardType:TextInputType.number,
            maxLength:6, inputFormatters:[FilteringTextInputFormatter.digitsOnly],
            decoration:InputDecoration(labelText:t.sms,errorText:invalid ? t.wrong : null)),
          FilledButton(onPressed:busy ? null : submit, child:Text(t.login)),
          TextButton(onPressed:seconds == 0 && !busy ? send : null,
            child:Text(seconds == 0 ? t.again : '${t.again} ($seconds)')),
          TextButton(onPressed:busy ? null : () {
            timer?.cancel();
            setState(() {sent = false; invalid = false;});
          }, child:Text(t.editPhone)),
        ],
      ]),
    );
  }
}

class Basket extends StatefulWidget {
  const Basket(this.shop, {super.key});
  final Shop shop;
  @override
  State<Basket> createState() => _BasketState();
}

class _BasketState extends State<Basket> {
  bool review = false;
  Future<void> checkout() async {
    final shop = widget.shop;
    if (shop.user == null) {
      final ok = await Navigator.push<bool>(context,
        MaterialPageRoute(builder: (_) => Login(shop)));
      if (!mounted || ok != true || shop.staff) return;
    }
    await shop.refresh();
    if (mounted && shop.rows.isNotEmpty && shop.rows.every((r) => r['available']==1)) {
      setState(() => review = true);
    }
  }

  @override
  Widget build(BuildContext context) {
    final shop = widget.shop;
    final t = AppLocalizations.of(context)!;
    final lang = t.localeName;
    if (shop.rows.isEmpty) return Center(child:Text(t.emptyCart));
    return Column(crossAxisAlignment:CrossAxisAlignment.stretch, children:[
      if (review) ...[
        Text(t.checkout,style:Theme.of(context).textTheme.titleLarge),
        Text(shop.user!['phone'] as String), Text(t.pickup), Text(t.payment),
      ],
      for (final row in shop.rows) Card(child:Padding(
        padding:const EdgeInsets.all(12),
        child:Column(children:[
          Row(children:[
            Photo(row['photo'] as String?,width:56,height:56),
            const SizedBox(width:12),
            Expanded(child:Text(row['id']==null ? t.unavailable : localized(row,'name',lang))),
            if (!review) IconButton(tooltip:t.remove,icon:const Icon(Icons.delete_outline),
              onPressed:()=>shop.change(row['product_id'] as int,0)),
          ]),
          Wrap(crossAxisAlignment:WrapCrossAlignment.center,children:[
            if (!review) IconButton(tooltip:t.less,icon:const Icon(Icons.remove),
              onPressed:()=>shop.change(row['product_id'] as int,-1)),
            Text("${row['quantity']} "),
            if (!review) IconButton(tooltip:t.more,icon:const Icon(Icons.add),
              onPressed:row['available']==1 ? ()=>shop.change(row['product_id'] as int,1) : null),
            Text(row['available']==1
              ? money((row['price'] as int)*(row['quantity'] as int),lang) : t.unavailable),
          ]),
        ]),
      )),
      Text('${t.total}  ${money(shop.total,lang)}',style:Theme.of(context).textTheme.titleLarge),
      const SizedBox(height:16),
      if (review)
        OutlinedButton(onPressed:()=>setState(()=>review=false),child:Text(t.backCart))
      else
        FilledButton(onPressed:shop.rows.every((r)=>r['available']==1) ? checkout : null,
          child:Text(t.nextStep)),
    ]);
  }
}
