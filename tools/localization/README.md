# Translations

SaveKey for Android is in the iPhone app's seven languages (English, German, Spanish, French,
Italian, Portuguese (Brazil) and Portuguese (Portugal)), plus Norwegian Bokmål and Nynorsk.

- `tables/strings_*.py` are the iPhone app's tables (from SaveKey-for-Iphone `Tools/Localization`),
  keyed by the iPhone's English text. Copy them again when the iPhone app changes.
- `android_strings.py` has the texts only the Android app has (or words differently), by resource name.
- `android_nordic.py` has the Norwegian Bokmål and Nynorsk of every text, by resource name (the
  iPhone app doesn't have Norwegian yet).
- `make_android_strings.py` writes `app/src/main/res/values-*/strings.xml`: for each English text in
  `values/strings.xml` it takes `android_strings.py`, or else the iPhone translation of the same
  English, so both apps use the same words.

After adding or changing an English text, add its translations to `android_strings.py` (unless the
iPhone app already has that exact text) and its Norwegian to `android_nordic.py`, then run:

```sh
python3 tools/localization/make_android_strings.py
```

The build fails if a text has no translation, its placeholders differ, or the generated files are
out of date. Don't edit the `values-*` files by hand.
