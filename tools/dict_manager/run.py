#!/usr/bin/env python3
"""Запуск программы: python3 tools/dict_manager/run.py. Закрыть: Ctrl+C в окне терминала."""
import glob, os, plistlib, subprocess, sys, urllib.request, webbrowser

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
PORT = int(os.environ.get("FRAHANG_PORT") or 8765)
URL = f"http://127.0.0.1:{PORT}/"
# Отдельный профиль Chrome только для окна программы. Основной профиль автора не трогаем никогда:
# раньше окно открывалось в основном профиле старым Chrome 98 из /Applications/Google Chrome.app,
# он не понимает данные нового Chrome, и тот выходил из всех аккаунтов.
WINDOW_PROFILE = os.path.expanduser("~/Library/Application Support/Frahang/chrome-window")


def find_chrome():
    """Самый новый Chrome из установленных (их может быть несколько: Google Chrome.app, Google Chrome 2.app)."""
    best = None
    for app in glob.glob("/Applications/Google Chrome*.app") + glob.glob(os.path.expanduser("~/Applications/Google Chrome*.app")):
        exe = os.path.join(app, "Contents", "MacOS", "Google Chrome")
        try:
            with open(os.path.join(app, "Contents", "Info.plist"), "rb") as f:
                version = tuple(int(x) for x in plistlib.load(f)["CFBundleShortVersionString"].split(".") if x.isdigit())
        except (OSError, KeyError, ValueError, plistlib.InvalidFileException):
            continue
        if os.path.exists(exe) and (best is None or version > best[0]):
            best = (version, exe)
    return best[1] if best else None


def open_window():
    if os.environ.get("FRAHANG_NO_OPEN"):
        return
    # Окно Chrome без адресной строки выглядит как отдельная программа
    chrome = find_chrome()
    if chrome:
        try:
            os.makedirs(WINDOW_PROFILE, exist_ok=True)
            subprocess.Popen([chrome, f"--user-data-dir={WINDOW_PROFILE}", "--no-first-run", "--no-default-browser-check",
                              f"--app={URL}", "--window-size=1500,950"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            return
        except OSError:
            pass
    webbrowser.open(URL)


def already_running():
    try:
        with urllib.request.urlopen(URL, timeout=1) as r:
            return r.headers.get("Server", "").startswith("Frahang")
    except Exception:
        return False


def main():
    if already_running():
        print("Программа уже запущена, открываю окно.")
        open_window()
        return
    print("Открываю базу. Первый запуск занимает около 20 секунд…", flush=True)
    import server
    httpd = server.serve(PORT)
    print(f"Готово: {URL}\nЧтобы закрыть программу, нажмите Ctrl+C в этом окне.", flush=True)
    open_window()
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        print("\nЗакрыто. Все правки сохранены.")


if __name__ == "__main__":
    main()
