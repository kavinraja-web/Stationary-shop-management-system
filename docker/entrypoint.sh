#!/usr/bin/env bash
set -e

export DISPLAY=:99

echo "Starting virtual X11 display (:99) for JavaFX..."
Xvfb :99 -screen 0 1380x860x24 -ac +extension GLX +render -noreset >/tmp/xvfb.log 2>&1 &

for i in $(seq 1 30); do
  if [ -S /tmp/.X11-unix/X99 ]; then
    break
  fi
  sleep 0.2
done

fluxbox >/tmp/fluxbox.log 2>&1 &
x11vnc -display :99 -forever -shared -nopw -rfbport 5900 -bg -o /tmp/x11vnc.log
websockify --web=/usr/share/novnc/ 6080 localhost:5900 >/tmp/websockify.log 2>&1 &
nginx -c /etc/nginx/nginx.conf

echo "Launching JavaFX 21 Stationery Shop Management System (Web: 8085, noVNC: 6080, Gateway: 8080)..."
exec java -Dprism.order=sw -Dprism.verbose=false -jar /app/app.jar
