# The NUC's tablet keeper

`tablets.sh` runs on the NUC (`nuc` on Tailscale, user `dwasnwk`) as `tablets.service`. Plug a tablet into the NUC and it is
switched to wireless debugging and kept connected; see `~/tablets.txt` for the ones it knows. The Fire HD 8 lives on the NUC's
USB, so it recovers from a restart by itself. The room's old Fire HD 7 does not: after a restart it needs the cable once.
The Skylight keeps its own setting and is listed by hand.

# The house hub

`compose.yaml` lives in `~/home-hub` on the NUC: `docker compose up -d`. Home Assistant is at http://192.168.1.121:8123, the Matter
server listens on the NUC only (127.0.0.1:5580). Pairings live in `~/home-hub/matter`; losing that folder means pairing again.
Linked 2026-12-27: the hall thermostat (Resideo Elite PRO S1200, node 1). Over Matter it shares temperature, setpoints and mode, and not
its humidity, air quality or presence radar.

## Hearing

`hearing.py` (service `greg-hearing.service`, port 8010) turns what the kitchen's microphone picks up into words, here, so none of it leaves the house. Sentinel's wall server (`/v1/hear`) is the only one that asks. If the NUC is off, that server falls back to Groq, which allows 100 clips a day per model.
