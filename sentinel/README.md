# The house hub

`home-hub.compose.yaml` lives on Sentinel as `~/home-hub/compose.yaml`: `docker compose up -d`. Home Assistant is on port 8123 and the
Matter server listens on Sentinel only (127.0.0.1:5580). Pairings live in `~/home-hub/matter`; losing that folder means pairing again.
Greg finds it through `transport.base` in `portfolio.greg_devices`.

Linked 2026-12-27: the hall thermostat (Resideo Elite PRO S1200, node 1). Over Matter it shares temperature, setpoints and mode, and not
its humidity, air quality or presence radar. Also here: Dad's bedroom Fire TV and the living-room Google TV. The Roku is asked directly.
