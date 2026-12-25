# Tesseract обращается к этим классам по имени из машинного кода. Без правил сборка их переименует,
# и чтение снимков сломается только в готовом приложении, а не в тестах.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
