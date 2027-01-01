<p align="center"><img src="docs/imagens/titulo.png" alt="Bunny Loader" width="373"></p>

<p align="center">
  <b>Play Terraria Mobile with mods</b>
</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=com.bunnyloader.potatolabs"><img alt="Get it on Google Play" src="https://play.google.com/intl/en_us/badges/images/generic/en-play-badge.png" height="60"></a>
</p>

<p align="center">
  <img alt="Android 7.0+" src="https://img.shields.io/badge/Android-7.0%2B-3DDC84">
  <a href="https://github.com/JonataOliveiraa/Bunny-Loader/wiki/Bunny-Loader-vs-tModLoader"><img alt="tModLoader-style API" src="https://img.shields.io/badge/API-tModLoader--style-8a5cf6"></a>
  <a href="LICENSE.md"><img alt="License: PolyForm Noncommercial" src="https://img.shields.io/badge/license-PolyForm%20Noncommercial-orange"></a>
</p>

<p align="center">
  <a href="https://discord.gg/HgH3CfC8yV"><img alt="Discord" src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fdiscord.com%2Fapi%2Fv9%2Finvites%2FHgH3CfC8yV%3Fwith_counts%3Dtrue&query=%24.approximate_member_count&label=Discord&suffix=%20members&logo=discord&logoColor=white&color=5865F2"></a>
  <a href="https://www.tiktok.com/@bunny_loader"><img alt="TikTok" src="https://img.shields.io/badge/TikTok-%40bunny__loader-000000?logo=tiktok&logoColor=white"></a>
</p>

<p align="center">
  <a href="https://discord.gg/eunzRDSvuj">Download</a> ·
  <a href="https://github.com/JonataOliveiraa/Bunny-Loader/wiki">Wiki</a> ·
  <a href="https://github.com/JonataOliveiraa/Bunny-Loader/wiki/Making-Mods">Make a mod</a> ·
  <a href="https://discord.gg/HgH3CfC8yV">Community</a>
</p>

Bunny Loader is a mod loader for the Android version of Terraria. It opens the
copy of the game installed on the device and runs a .NET runtime in the same
process, where mods written in C# are loaded and can call and hook the game's
own code.

## ARM32 support

This branch brings Bunny Loader to 32-bit Android (`armeabi-v7a`). Today the
loader runs only on ARM64. Most of the native code already compiles for ARM32,
but the C# bridge, the hooks and the patches to the game's code still assume
64 bits, so there is no playable ARM32 build yet.

[ARM32.md](docs/ARM32.md) has the roadmap, where to start and useful links.
