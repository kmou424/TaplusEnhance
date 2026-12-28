# Run directly when the manager already shares the requested mount namespace.
# Probe nsenter syntax separately: never retry a partially executed mount.
in_mount_ns() {
    local target current
    target=$(readlink "/proc/$1/ns/mnt") || return 1
    current=$(readlink /proc/self/ns/mnt) || return 1
    if [ -n "$target" ] && [ "$current" = "$target" ]; then
        shift
        "$@"
    else
        local pid=$1
        shift
        if [ "$(nsenter -m/proc/"$pid"/ns/mnt -- readlink /proc/self/ns/mnt 2>/dev/null)" = "$target" ]; then
            nsenter -m/proc/"$pid"/ns/mnt -- "$@"
        elif [ "$(nsenter -t "$pid" -m -- readlink /proc/self/ns/mnt 2>/dev/null)" = "$target" ]; then
            nsenter -t "$pid" -m -- "$@"
        else
            echo "无法进入挂载命名空间 pid=$pid $target" >&2
            return 1
        fi
    fi
}
