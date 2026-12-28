# The NUC's tablet keeper

`tablets.sh` runs on the NUC (`nuc` on Tailscale, user `dwasnwk`) as `tablets.service`. Plug a tablet into the NUC and it is
switched to wireless debugging and kept connected; see `~/tablets.txt` for the ones it knows. The Fire HD 8 lives on the NUC's
USB, so it recovers from a restart by itself. The room's old Fire HD 7 does not: after a restart it needs the cable once.
The Skylight keeps its own setting and is listed by hand.
