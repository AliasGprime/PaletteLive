# Les bibliothèques fournissent leurs propres règles, sauf Glance pour les actions du widget : il les crée par leur nom.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
-keepattributes *Annotation*, InnerClasses
