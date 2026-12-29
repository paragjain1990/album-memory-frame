package com.cyt.albumdream;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;

import java.net.Inet4Address;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The always-on part: one setup server per TV process, and the announcing/finding of other TVs on the home network
 * (mDNS service "_albumtv._tcp", with the TV's id and name as attributes). Started by HubService, and by the screen.
 */
final class Hub {
    static final String TYPE = "_albumtv._tcp.";

    /** Another TV seen on the network. */
    static final class Found {
        final String id, name, host;
        final int port;
        Found(String id, String name, String host, int port) { this.id = id; this.name = name; this.host = host; this.port = port; }
    }

    static final Map<String, Found> found = new ConcurrentHashMap<>();
    static final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    private static SetupServer server;
    private static int port;
    private static Context app;
    private static NsdManager nsd;
    private static NsdManager.RegistrationListener regListener;
    private static final Map<String, String> serviceToId = new HashMap<>();
    private static final ArrayDeque<NsdServiceInfo> toResolve = new ArrayDeque<>();
    private static boolean resolving;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private Hub() { }

    static synchronized void ensure(Context c) {
        if (server != null) return;
        app = c.getApplicationContext();
        try {
            server = new SetupServer(app, () -> { for (Runnable r : listeners) r.run(); });
            port = server.start();
        } catch (Exception e) {
            server = null;
            return;
        }
        try {
            nsd = (NsdManager) app.getSystemService(Context.NSD_SERVICE);
            announce();
            discover();
        } catch (Throwable ignored) { }
    }

    static int port() { return port; }

    /** A fresh one-time code for the QR page; valid until closeToken(). Null if the server is not running. */
    static String openToken(Context c) {
        ensure(c);
        return server == null ? null : server.openToken();
    }

    static void closeToken() { if (server != null) server.closeToken(); }

    /** The 4-digit code a phone is waiting to be given (shown on the TV), or null. */
    static String pin() { return server == null ? null : server.pin(); }

    static void cancelPin() { if (server != null) server.cancelPin(); }

    // ---- announce / discover ----

    /** (Re)announces this TV with its current name. */
    static synchronized void announce() {
        if (nsd == null || app == null || server == null) return;
        try {
            if (regListener != null) { try { nsd.unregisterService(regListener); } catch (Exception ignored) { } }
            NsdServiceInfo info = new NsdServiceInfo();
            info.setServiceName("albumtv-" + Identity.id(app));
            info.setServiceType(TYPE);
            info.setPort(port);
            info.setAttribute("id", Identity.id(app));
            info.setAttribute("name", Identity.name(app));
            regListener = new NsdManager.RegistrationListener() {
                @Override public void onRegistrationFailed(NsdServiceInfo s, int e) { }
                @Override public void onUnregistrationFailed(NsdServiceInfo s, int e) { }
                @Override public void onServiceRegistered(NsdServiceInfo s) { }
                @Override public void onServiceUnregistered(NsdServiceInfo s) { }
            };
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, regListener);
        } catch (Throwable ignored) { }
    }

    private static void discover() {
        try {
            nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, new NsdManager.DiscoveryListener() {
                @Override public void onStartDiscoveryFailed(String t, int e) { }
                @Override public void onStopDiscoveryFailed(String t, int e) { }
                @Override public void onDiscoveryStarted(String t) { }
                @Override public void onDiscoveryStopped(String t) { }
                @Override public void onServiceFound(NsdServiceInfo s) {
                    if (s.getServiceName() != null && s.getServiceName().equals("albumtv-" + Identity.id(app))) return;
                    synchronized (toResolve) { toResolve.add(s); }
                    main.post(Hub::resolveNext);
                }
                @Override public void onServiceLost(NsdServiceInfo s) {
                    String id;
                    synchronized (serviceToId) { id = serviceToId.remove(s.getServiceName()); }
                    if (id != null) { found.remove(id); for (Runnable r : listeners) r.run(); }
                }
            });
        } catch (Throwable ignored) { }
    }

    /** Android resolves one service at a time. */
    private static void resolveNext() {
        NsdServiceInfo s;
        synchronized (toResolve) {
            if (resolving || (s = toResolve.poll()) == null) return;
            resolving = true;
        }
        try {
            nsd.resolveService(s, new NsdManager.ResolveListener() {
                @Override public void onResolveFailed(NsdServiceInfo i, int e) { done(); }
                @Override public void onServiceResolved(NsdServiceInfo i) {
                    try { learn(i); } catch (Exception ignored) { }
                    done();
                }
                private void done() {
                    synchronized (toResolve) { resolving = false; }
                    main.post(Hub::resolveNext);
                }
            });
        } catch (Throwable t) {
            synchronized (toResolve) { resolving = false; }
        }
    }

    private static void learn(NsdServiceInfo i) {
        Map<String, byte[]> at = i.getAttributes();
        if (at == null || at.get("id") == null || i.getHost() == null || !(i.getHost() instanceof Inet4Address)) return;
        String id = new String(at.get("id"));
        String name = Identity.cleanName(at.get("name") == null ? "" : new String(at.get("name")));
        String host = i.getHost().getHostAddress();
        if (!id.matches("[0-9a-f]{8}") || id.equals(Identity.id(app)) || !SetupServer.privateClient(i.getHost())) return;
        if (name.isEmpty()) name = "TV " + id.substring(0, 4);
        found.put(id, new Found(id, name, host, i.getPort()));
        synchronized (serviceToId) { serviceToId.put(i.getServiceName(), id); }
        if (Identity.peer(app, id) != null) Identity.savePeer(app, id, name, host, i.getPort(), null);   // keep a paired TV's address current
        for (Runnable r : listeners) r.run();
    }
}
