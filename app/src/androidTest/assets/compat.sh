# Things people do in normal Termux. Each line reports PASS or FAIL; nothing stops the run.
export DEBIAN_FRONTEND=noninteractive
cd "$HOME"
chk() {
  name="$1"; shift
  if out=$(timeout 600 bash -c "$*" 2>&1 </dev/null); then echo "CHK PASS $name"
  else echo "CHK FAIL $name ($?): $(echo "$out" | tail -n 3 | tr '\n' ' ' | cut -c1-250)"; fi
}
chk install "pkg install -y clang make nodejs-lts php tmux openssh curl openssl-tool vim termux-tools proot-distro iproute2"
chk dns-https "curl -sSfI https://termux.dev"
chk shebang-env "printf '#!/usr/bin/env bash\necho ok\n' > s.sh && chmod +x s.sh && ./s.sh"
chk shebang-binsh "printf '#!/bin/sh\necho ok\n' > t.sh && chmod +x t.sh && ./t.sh"
chk clang "printf '#include <stdio.h>\nint main(){puts(\"ok\");return 0;}\n' > a.c && clang a.c -o a && ./a"
chk make "printf 'all:\n\t@echo ok\n' > Makefile && make"
chk node "node -e 'console.log(1)' && npm --version"
chk php "php -r 'echo 1;'"
chk tmux "tmux new -d -s x 'sleep 20' && tmux ls && tmux kill-server"
chk sshd "sshd && sleep 3 && ssh-keyscan -p 8022 127.0.0.1 | grep -q ssh; r=\$?; pkill sshd; exit \$r"
chk http-server "(python -m http.server 8099 >/dev/null 2>&1 & p=\$!; sleep 4; curl -sf http://127.0.0.1:8099/ >/dev/null; r=\$?; kill \$p; exit \$r)"
chk tmpdir "echo 1 > \$TMPDIR/x && mktemp"
chk vim "vim --version"
chk ping "ping -c 1 -W 3 127.0.0.1"
chk android-getprop "getprop ro.build.version.release"
chk termux-info "termux-info"
chk setup-storage "command -v termux-setup-storage"
chk open-url "command -v termux-open-url && command -v termux-open"
chk wake-lock "command -v termux-wake-lock"
chk ip-tool "ip addr || ifconfig"
chk ps "ps -ef | head -n 3"
chk distro-install "proot-distro install alpine"
chk distro-login "proot-distro login alpine -- echo ok"
echo CHK-DONE
