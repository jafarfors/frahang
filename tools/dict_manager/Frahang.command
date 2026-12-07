#!/bin/zsh
# Двойной щелчок в Finder запускает программу
cd "$(dirname "$0")" || exit 1
exec python3 run.py
