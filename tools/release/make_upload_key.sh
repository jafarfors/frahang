#!/bin/bash
# Создаёт ключ загрузки для Google Play и файл keystore.properties (оба в git не попадают).
# Запускает автор сам: пароли вводятся здесь и никуда не отправляются.
#   bash tools/release/make_upload_key.sh
# Ключ кладётся в ~/Documents/Frahang-keys/. ОБЯЗАТЕЛЬНО сохраните копию этой папки и пароли
# (например, на флешке и в менеджере паролей): без ключа нельзя будет выпускать обновления.
set -e
cd "$(dirname "$0")/../.."
KEYTOOL="/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool"
DIR="$HOME/Documents/Frahang-keys"
KS="$DIR/frahang-upload.jks"
ALIAS="upload"

if [ -f keystore.properties ]; then
  echo "keystore.properties уже есть. Чтобы создать ключ заново, сначала уберите его."
  exit 1
fi
mkdir -p "$DIR"
if [ -f "$KS" ]; then
  echo "Ключ уже есть: $KS"
else
  read -r -s -p "Придумайте пароль для ключа (не меньше 8 знаков): " P1; echo
  read -r -s -p "Повторите пароль: " P2; echo
  [ "$P1" = "$P2" ] || { echo "Пароли не совпали."; exit 1; }
  [ ${#P1} -ge 8 ] || { echo "Пароль короче 8 знаков."; exit 1; }
  "$KEYTOOL" -genkeypair -v -keystore "$KS" -alias "$ALIAS" -keyalg RSA -keysize 4096 -validity 10000 \
    -storepass "$P1" -keypass "$P1" -dname "CN=Frahang, O=Frahang"
fi
[ -n "$P1" ] || { read -r -s -p "Пароль ключа: " P1; echo; }
umask 077
cat > keystore.properties <<PROPS
storeFile=$KS
storePassword=$P1
keyAlias=$ALIAS
keyPassword=$P1
PROPS
echo
echo "Готово. keystore.properties создан, ключ: $KS"
echo
echo "SHA-1 ключа загрузки (нужен в Google Cloud для входа через Google):"
"$KEYTOOL" -list -v -keystore "$KS" -alias "$ALIAS" -storepass "$P1" | grep "SHA1:"
echo "SHA-1 отладочного ключа (для сборок с компьютера):"
"$KEYTOOL" -list -v -keystore "$HOME/.android/debug.keystore" -alias androiddebugkey -storepass android 2>/dev/null | grep "SHA1:" || echo "  отладочного ключа нет"
