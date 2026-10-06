#!/usr/bin/env bash
# Affiche les logs applicatifs et la trace HTTP du client Google (build debug).
# Voir docs/PLAN_VERIFICATION.md, étape 1.
# Usage : scripts/debug-logs.sh [-c]   (-c : vide le tampon logcat avant de commencer)
set -euo pipefail

# Active la sortie de java.util.logging (niveau CONFIG -> DEBUG) pour le tag HttpTransport.
adb shell setprop log.tag.HttpTransport DEBUG

if [[ "${1:-}" == "-c" ]]; then
  adb logcat -c
fi

exec adb logcat -v time -s \
  AuthViewModel:V AuthService:V ConfigRepository:V GoogleCalendarRepo:V \
  MonthlyCalendarVM:V SetupWizardVM:V AdminViewModel:V LocalCacheManager:V \
  NavigationViewModel:V BearerTokenInitializer:V DelegatingCallback:V AccessTokenHolder:V \
  HttpTransport:V AndroidRuntime:E
