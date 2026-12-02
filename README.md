# Xcmtra

مستودع إضافات عربية لتطبيق Tachimanga. أول إضافة هي **UniManga**، وتدعم تصفح الموقع والبحث وعرض الفصول وصفحاتها. الإصدار الحالي `1.6.1`. جُرّب البحث وعرض الفصول والقراءة داخل Tachimanga على الآيباد.

## الاختبار على الآيفون أو الآيباد

1. احفظ ملف `xcmtra-unimanga-1.6.1.jar` في تطبيق **الملفات**.
2. في Tachimanga افتح **تصفح ← الإضافات ← +** واختر ملف الإضافة من تطبيق الملفات.
3. افتح **تصفح ← المصادر ← UniManga**. ابحث عن **Against the Gods** أو **ضد الآلهة** ثم افتح الفصل 0 لتجربة القراءة.
4. لتحديث فصول العمل بعد إضافته إلى المكتبة، حدّث قائمة فصوله داخل Tachimanga.

تحقّقنا من بناء الملف وتوقيعه، ومن العثور على العمل باللغتين واستخراج 812 رابط فصل و14 رابط صورة للفصل 0 من صفحات الموقع وقت الاختبار. يحتاج التثبيت والقراءة داخل Tachimanga إلى اختبار على جهاز iOS. [دليل تثبيت الإضافات من ملف محلي](https://tachimanga.app/help/guides/extensions.html).

## الملفات

| الملف | استخدامه |
| --- | --- |
| `jar/xcmtra-unimanga-1.6.1.jar` | ملف الإضافة للتثبيت المحلي. |
| `src/ar/unimanga/` | كود الإضافة وملف تعريفها. |
| `index.pb` | فهرس المستودع بصيغة Protobuf. |
| `index.json` | نسخة مقروءة من بيانات الفهرس. |
| `tools/build.py` | بناء ملف الإضافة وتوقيعه وتوليد الفهرس محليًا. |

## إعادة البناء والتحديث

يتطلب البناء Python 3 وJava 21 مع وحدتي `jdk.compiler` و`jdk.jartool`. يستخدم اتصال الإنترنت لتنزيل تبعيات البناء، ويضع نواتج البناء في المجلد المحلي.

```sh
python -m pip install grpcio-tools
python tools/build.py
```

عند تعديل الإضافة، حدّث رقم الإصدار ورقم البناء في `tools/build.py` و`src/ar/unimanga/AndroidManifest.xml`. احتفظ باسم الحزمة ومعرّف المصدر نفسيهما. لبناء الإصدارات التي ستوزعها، اضبط `XCMTRA_KEYSTORE` على مسار مفتاح PKCS12 الخاص بك، و`XCMTRA_KEY_ALIAS` على اسمه، و`XCMTRA_KEY_PASSWORD` على كلمة مروره. استخدم مفتاح التوقيع نفسه في التحديثات اللاحقة. الملف المرفق موقّع بمفتاح تطوير محلي، ومفتاحه الخاص خارج الحزمة. إذا انتقلت إلى مفتاح توزيع مختلف، فقد تحتاج إلى إزالة النسخة التجريبية قبل تثبيت إصدار التوزيع.

## إضافة المستودع عبر الرابط

افتح **مستودعات الإضافات ← إضافة مستودع ← عن طريق الرابط** في Tachimanga، والصق:

```text
https://raw.githubusercontent.com/Xcmtra/Xcmtra/main/index.pb
```

بعد إضافة المستودع، اختر **UniManga** من قائمة إضافاته. إذا ثبّتَّ ملف الإضافة محليًا، يمكنك متابعة القراءة من **تصفح ← المصادر ← UniManga**. [دليل مستودعات Tachimanga](https://tachimanga.app/help/guides/repositories.html).

مخطط الفهرس من [Keiyoushi Extensions Source](https://github.com/keiyoushi/extensions-source/blob/main/.github/scripts/index.proto)، المبني على مخطط Tachiyomix.

## المصادر المضافة

يضم Xcmtra إضافة **UniManga** و15 إضافة عربية أو متعددة اللغات تشمل العربية:

| القسم | المصادر |
| --- | --- |
| مانغا ومانهوا ومانها | 3asq، Area Manga، Azora، HizoManga، Kawii Manga، MangaDar، MangaSpark، Onma، Team X |
| القصص المصوّرة | ComicsGate، Dragon Ball Multiverse، NamiComi |
| للبالغين (+18) | AR Hentai، Arabs Hentai، Hentai Lek |

الإضافات الخمس عشرة من [Keiyoushi Extensions](https://github.com/keiyoushi/extensions-source) بترخيص Apache 2.0. أُعيد توقيع ملفات JAR بمفتاح Xcmtra، ولكل إضافة أسماء فريدة لفئاتها الداخلية لمنع تعارض التحميل. أداة إعادة تسمية الفئات موجودة في `tools/IsolateJar.java`. تبقى الأيقونات على روابطها الأصلية. راجع [رخصة Keiyoushi](third-party/keiyoushi-LICENSE.txt) و[بيانات الإصدارات الأصلية](third-party/keiyoushi-sources.json).

حدّث قائمة **Xcmtra** داخل Tachimanga. إذا سبق تثبيت إضافة من مستودع آخر وظهر تعارض في التوقيع عند تحديثها، احتفظ بالنسخة العاملة حتى تتأكد من حفظ مكتبتك. يمكنك إزالة مستودع قديم بعد التأكد من أن كل الإضافات التي تحتاجها موجودة في Xcmtra وأنها تفتح فصولها. إذا أردت إعادة بناء الفهرس بمفتاح مختلف، أعد توقيع ملفات JAR الخمسة عشر وحدّث بصمة المفتاح في ملف بياناتها أولًا.
