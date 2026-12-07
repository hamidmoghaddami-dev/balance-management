#!/bin/sh
# Maven wrapper fallback script
if command -v mvn >/dev/null 2>&1; then
    exec mvn "$@"
fi

echo "ERROR: Maven ('mvn') is not found on PATH."
echo "Please install Maven or ensure 'mvn' is in PATH."
exit 1
