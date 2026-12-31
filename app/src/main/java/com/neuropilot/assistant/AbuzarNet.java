package com.neuropilot.assistant;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import okhttp3.ConnectionPool;
import okhttp3.Dispatcher;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

final class AbuzarNet {
    private static volatile OkHttpClient instance;
    private static volatile OkHttpClient wsInstance;

    private AbuzarNet() {}

    private static final Interceptor TRANSIENT_RETRY = chain -> {
        Request req = chain.request();
        Response resp = chain.proceed(req);
        int code = resp.code();
        if ((code == 502 || code == 503 || code == 504) && "GET".equalsIgnoreCase(req.method())) {
            resp.close();
            try { Thread.sleep(350L); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); throw new IOException("Retry interrupted", ie); }
            return chain.proceed(req);
        }
        return resp;
    };

    static OkHttpClient client() {
        if (instance == null) {
            synchronized (AbuzarNet.class) {
                if (instance == null) {
                    Dispatcher disp = new Dispatcher();
                    disp.setMaxRequests(32);
                    disp.setMaxRequestsPerHost(10);
                    instance = new OkHttpClient.Builder()
                        .dispatcher(disp)
                        .connectionPool(new ConnectionPool(6, 5, TimeUnit.MINUTES))
                        .connectTimeout(12, TimeUnit.SECONDS)
                        .readTimeout(45, TimeUnit.SECONDS)
                        .writeTimeout(25, TimeUnit.SECONDS)
                        .pingInterval(10, TimeUnit.SECONDS)
                        .retryOnConnectionFailure(true)
                        .addInterceptor(TRANSIENT_RETRY)
                        .build();
                }
            }
        }
        return instance;
    }

    static OkHttpClient wsClient() {
        if (wsInstance == null) {
            synchronized (AbuzarNet.class) {
                if (wsInstance == null) {
                    wsInstance = new OkHttpClient.Builder()
                        .connectTimeout(14, TimeUnit.SECONDS)
                        .readTimeout(0, TimeUnit.MILLISECONDS)
                        .writeTimeout(25, TimeUnit.SECONDS)
                        .pingInterval(10, TimeUnit.SECONDS)
                        .retryOnConnectionFailure(true)
                        .build();
                }
            }
        }
        return wsInstance;
    }

    static boolean isOnline(Context ctx) {
        if (ctx == null) return false;
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network net = cm.getActiveNetwork();
            if (net == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            if (caps == null) return false;
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false;
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return true;
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isOnWifi(Context ctx) {
        if (ctx == null) return false;
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network net = cm.getActiveNetwork();
            if (net == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String networkTypeLabel(Context ctx) {
        if (ctx == null) return "Offline";
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "Offline";
            Network net = cm.getActiveNetwork();
            if (net == null) return "Offline";
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return "Offline";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "5G/Mobile";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet";
            return "Online";
        } catch (Throwable ignored) {
            return "Offline";
        }
    }
}
