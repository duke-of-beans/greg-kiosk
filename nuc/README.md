# The NUC's tablet keeper

`tablets.sh` runs on the NUC (`nuc` on Tailscale, user `dwasnwk`) as `tablets.service`. Plug a tablet into the NUC and it is
switched to wireless debugging and kept connected; see `~/tablets.txt` for the ones it knows. The Fire HD 8 lives on the NUC's
USB, so it recovers from a restart by itself. The room's old Fire HD 7 does not: after a restart it needs the cable once.
The Skylight keeps its own setting and is listed by hand.

# The house hub

Runs on Sentinel, not here, since 2026-12-29, so the thermostat and TVs work with the NUC off. See `sentinel/README.md`. The NUC's old
copy (`~/home-hub`) is stopped with restart off. Never start it while Sentinel's runs: both hold the same Matter identity.

## Hearing

`hearing.py` (service `greg-hearing.service`, port 8010) turns what the kitchen's microphone picks up into words, here, so none of it leaves the house. Sentinel's wall server (`/v1/hear`) is the only one that asks. If the NUC is off, that server falls back to Groq, which allows 100 clips a day per model.
