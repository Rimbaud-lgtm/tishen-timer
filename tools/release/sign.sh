#!/usr/bin/env bash
# 给安装包签上正式密钥。没有密钥就报错停下，绝不改用别的密钥。
#
#   sign.sh check                  只检查密钥能不能用
#   sign.sh sign 未签名.apk 输出.apk
#
# 密钥从环境变量读：
#   ANDROID_SIGNING_KEY       密钥文件（PKCS#12）的 base64
#   ANDROID_SIGNING_PASSWORD  密钥文件的密码
set -euo pipefail

fail() {
  echo "::error title=没有签名::$1"
  exit 1
}

[ -n "${ANDROID_SIGNING_KEY:-}" ] ||
  fail "缺少 ANDROID_SIGNING_KEY。请先运行 tools/release/make-signing-key.ps1，再把它加到仓库的 Settings → Secrets and variables → Actions。"
[ -n "${ANDROID_SIGNING_PASSWORD:-}" ] ||
  fail "缺少 ANDROID_SIGNING_PASSWORD。请把密钥的密码加到仓库的 Settings → Secrets and variables → Actions。"

# 从网页粘贴时可能带上换行。
KEY_PASSWORD="$(printf %s "$ANDROID_SIGNING_PASSWORD" | tr -d '\r\n')"
export KEY_PASSWORD

umask 077
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
STORE="$WORK/key.p12"
printf %s "$ANDROID_SIGNING_KEY" | tr -d '[:space:]' | base64 -d > "$STORE" 2> /dev/null ||
  fail "ANDROID_SIGNING_KEY 不是完整的 base64，可能没有复制全。"

LIST="$(keytool -list -v -keystore "$STORE" -storetype PKCS12 -storepass:env KEY_PASSWORD 2> /dev/null)" ||
  fail "打不开密钥：ANDROID_SIGNING_KEY 和 ANDROID_SIGNING_PASSWORD 对不上，或者密钥没有复制全。"
[ "$(grep -c PrivateKeyEntry <<< "$LIST")" = 1 ] || fail "密钥文件里应该正好有一把私钥。"
! grep -qi 'CN=Android Debug' <<< "$LIST" || fail "这是安卓调试密钥，不能用来发布。"

case "${1:-}" in
  check)
    echo "密钥可以使用。"
    ;;
  sign)
    IN="$2"
    OUT="$3"
    VERSION="$(ls "$ANDROID_HOME/build-tools" | grep -E '^[0-9.]+$' | sort -V | tail -1)" || fail "没有找到 Android build-tools。"
    TOOLS="$ANDROID_HOME/build-tools/$VERSION/"
    "${TOOLS}zipalign" -f 4 "$IN" "$WORK/aligned.apk" # 要在签名之前对齐
    # 不写 --ks-key-alias：里面只有一把私钥，apksigner 会直接用它。
    "${TOOLS}apksigner" sign --ks "$STORE" --ks-type PKCS12 --ks-pass env:KEY_PASSWORD --v4-signing-enabled false --out "$OUT" "$WORK/aligned.apk"
    "${TOOLS}zipalign" -c 4 "$OUT" || fail "安装包没有对齐。"
    # 证书指纹是公开信息，每个安装包里都有。
    "${TOOLS}apksigner" verify --verbose --print-certs "$OUT" | grep -E 'Verified using|DN:|certificate SHA-256'
    ;;
  *)
    echo "用法：sign.sh check | sign 未签名.apk 输出.apk" >&2
    exit 2
    ;;
esac
