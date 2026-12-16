## PixelAutoMessage

PixelAutoMessage sends messages to all players at a configured interval, with hover text and click actions.

This branch (`2.1`) is PixelAutoMessages 2.1 for SpongeNeo (Minecraft 26.4, SpongeAPI 22), with the same
`pixelautomessages.conf` as 2.0. PixelAutoMessages 2.0 for SpongeNeo (Minecraft 26.3, SpongeAPI 21) is on `4.0`, and the
SpongeAPI 7 version stays on `master`.

Build with JDK 25:

```
gradlew build
```

The plugin jar is `build/libs/PixelAutoMessages-<version>.jar`; put it in `mods/plugins`.

## Config

It reads the same `config/pixelautomessages/pixelautomessages.conf` as before:

- `configs.interval`: seconds between messages, `configs.prefix`: text put before every message,
  `configs.random`: pick messages at random instead of in order.
- `messages`: one entry per message, keyed by number (`"0"`, `"1"`, ...), with `a-message`, `b-players-online`,
  `c-permission`, `d-on-hover`, `e-suggest-cmd`, `f-click-cmd` and `g-click-url`. All but the permission accept
  `{player}`. Use only one of the three click fields per message.

`/pam reload` (permission `pam.cmd.reload`) reloads the file and restarts the timer.

## Differences from the SpongeAPI 7 version

- Messages are sent in the order of their numbers, and gaps in the numbering are skipped instead of sending nothing for
  that turn.
- `{player}` is filled in with each receiving player's name. The old version kept the first player's name for everyone
  after it.

Original plugin by FabioZumbi12: https://github.com/FabioZumbi12/Sponge-PixelAutoMessage
