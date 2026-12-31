# Included components

The Windows x64 package extracts these components alongside Bedside under the current user's local application data folder. No global runtime installation is performed.

| Component | Source | Included notices and source |
| --- | --- | --- |
| Node.js 22.24.0 | https://nodejs.org/dist/v22.24.0/ | `LICENSE` |
| qrcode-terminal | https://github.com/gtanner/qrcode-terminal | `node_modules/npm/node_modules/qrcode-terminal/` including LICENSE and vendor sources |
| CPython 3.12.13, Tcl/Tk 8.6 | https://github.com/astral-sh/python-build-standalone/releases/tag/20260510 | `python/LICENSE.txt`, `python/tcl/tk8.6/license.terms` |
| Mutagen 1.48.1 | https://pypi.org/project/mutagen/1.48.1/ | Python source in `python/Lib/site-packages/mutagen/`, GPL-2.0-or-later in `python/Lib/site-packages/mutagen-1.48.1.dist-info/licenses/COPYING` |
