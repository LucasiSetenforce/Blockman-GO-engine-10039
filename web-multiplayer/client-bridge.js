/*
 * Browser/WebView room bridge prototype.
 * A native Blockman integration must inject this script and explicitly connect
 * its game events/state to MPBridge.sendState / MPBridge.onStateReceived.
 * It does not currently control the native RakNet game client by itself.
 */
(function (global) {
  'use strict';
  var socket = null;
  var room = '';
  var callbacks = [];
  var statusCallbacks = [];
  var endpoint = '';

  function status(value) {
    statusCallbacks.slice().forEach(function (fn) { try { fn(value); } catch (_) {} });
    var node = document.getElementById('mpbridge-status');
    if (node) node.textContent = value;
  }

  var bridge = {
    joinRoom: function (code, url) {
      code = String(code || '').trim().toUpperCase();
      if (!/^[A-Z0-9]{4,10}$/.test(code)) throw new Error('Room code must be 4–10 letters or numbers.');
      endpoint = url || endpoint || (document.currentScript && document.currentScript.getAttribute('data-ws-url')) || '';
      if (!endpoint) throw new Error('Set the WebSocket server URL first.');
      if (socket) socket.close();
      room = code;
      socket = new WebSocket(endpoint);
      socket.onopen = function () { socket.send(JSON.stringify({ type: 'join', code: room })); status('Connected; joining ' + room); };
      socket.onmessage = function (event) {
        var message;
        try { message = JSON.parse(event.data); } catch (_) { return; }
        if (message.type === 'joined') status('In room ' + message.code + ' · ' + message.players + ' player(s)');
        else if (message.type === 'peer-joined') status('A player joined · ' + message.players + ' player(s)');
        else if (message.type === 'peer-left') status('A player left · ' + message.players + ' player(s)');
        else if (message.type === 'error') status(message.error);
        else if (message.type === 'state') callbacks.slice().forEach(function (fn) { try { fn(message.state); } catch (_) {} });
      };
      socket.onerror = function () { status('Connection error'); };
      socket.onclose = function () { status('Disconnected'); };
    },
    sendState: function (data) {
      if (!socket || socket.readyState !== WebSocket.OPEN || !room) return false;
      socket.send(JSON.stringify({ type: 'state', state: data }));
      return true;
    },
    onStateReceived: function (callback) {
      if (typeof callback !== 'function') throw new TypeError('callback must be a function');
      callbacks.push(callback);
      return function () { callbacks = callbacks.filter(function (fn) { return fn !== callback; }); };
    },
    onStatusChanged: function (callback) {
      if (typeof callback !== 'function') throw new TypeError('callback must be a function');
      statusCallbacks.push(callback);
      return function () { statusCallbacks = statusCallbacks.filter(function (fn) { return fn !== callback; }); };
    },
    disconnect: function () { room = ''; if (socket) socket.close(); socket = null; status('Disconnected'); }
  };
  global.MPBridge = bridge;

  function createOverlay() {
    if (!document.body || document.getElementById('mpbridge-panel')) return;
    var style = document.createElement('style');
    style.textContent = '#mpbridge-toggle{position:fixed;right:12px;bottom:12px;z-index:2147483647;padding:9px 12px;border:0;border-radius:10px;background:#176b57;color:#fff;font:600 14px sans-serif}#mpbridge-panel{position:fixed;right:12px;bottom:58px;z-index:2147483647;width:260px;padding:12px;border-radius:12px;background:#fff;color:#18231f;box-shadow:0 4px 20px #0006;font:14px sans-serif}#mpbridge-panel[hidden]{display:none}#mpbridge-panel input,#mpbridge-panel button{box-sizing:border-box;width:100%;margin-top:7px;padding:9px}#mpbridge-status{margin-top:8px;overflow-wrap:anywhere}';
    document.head.appendChild(style);
    var toggle = document.createElement('button'); toggle.id = 'mpbridge-toggle'; toggle.textContent = 'MP';
    var panel = document.createElement('div'); panel.id = 'mpbridge-panel'; panel.hidden = true;
    var url = document.createElement('input'); url.placeholder = 'ws://host:3000/ws'; url.setAttribute('aria-label', 'WebSocket URL');
    var code = document.createElement('input'); code.placeholder = 'Room code'; code.maxLength = 10; code.setAttribute('aria-label', 'Room code');
    var join = document.createElement('button'); join.textContent = 'Join room';
    var leave = document.createElement('button'); leave.textContent = 'Disconnect';
    var label = document.createElement('div'); label.id = 'mpbridge-status'; label.textContent = 'Disconnected';
    toggle.onclick = function () { panel.hidden = !panel.hidden; };
    join.onclick = function () { try { bridge.joinRoom(code.value, url.value); } catch (error) { status(error.message); } };
    leave.onclick = bridge.disconnect;
    panel.appendChild(url); panel.appendChild(code); panel.appendChild(join); panel.appendChild(leave); panel.appendChild(label);
    document.body.appendChild(toggle); document.body.appendChild(panel);
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', createOverlay, { once: true });
  else createOverlay();
})(window);
