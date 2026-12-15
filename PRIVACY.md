# Hephaestus privacy policy

_Last updated: December 13, 2026_

Hephaestus is an open-source Android app, developed by Giulio Romualdi, for viewing machine learning
experiments stored in Weights & Biases (W&B). This policy explains what data the app handles.

## Summary

Hephaestus has no servers of its own and does not collect, sell or share any personal data. It
contains no analytics, advertising, crash reporting or tracking libraries.

## Data the app handles

* **W&B API key and server addresses.** You enter them to sign in. They are sent only to the W&B
  server you choose, over HTTPS, to authenticate your requests. If you enable **Remember on this
  device**, they are stored on your device encrypted with a key held by the Android Keystore, in a
  location excluded from backups. Signing out deletes them.
* **Your W&B data** (projects, runs, metrics, logs, files and media) is downloaded from your W&B
  server, or from the storage links that server returns, and displayed in the app. It is kept only
  in memory, except files you explicitly download, which Android saves in your Downloads folder.
* **Preferences** (recent projects and chart settings) are stored on your device and excluded
  from backups.

## Third parties

When you use the app, your device communicates directly with the W&B installation you sign in to
and with the cloud storage it links to. Their handling of data is governed by their own policies,
for example the [Weights & Biases privacy policy](https://wandb.ai/site/privacy). Links you open in
the browser are handled by your browser.

## Children

Hephaestus is a developer tool and is not directed at children.

## Contact

Questions about this policy: open an issue in the project repository.
