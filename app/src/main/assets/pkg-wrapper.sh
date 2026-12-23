#!/system/bin/sh
export OPENCODE_XZ="__XZ__"
export OPENCODE_BUSYBOX="__BB__"
exec "__BUN__" --smol --no-install --no-env-file --no-warnings "__JS__" "$@"
