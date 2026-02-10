package org.example;

import java.net.*;
import java.util.*;

public class AccurateLocalIP {

    /**
     * Определяет локальный IP, который фактически используется для выхода в интернет.
     * Алгоритм:
     * 1. Пробуем подключиться к публичному DNS серверу
     * 2. Смотрим, через какой локальный адрес прошло соединение
     * 3. Проверяем, что адрес не loopback и не link-local
     */
    public static String getActiveLocalIP() {
        List<String> candidates = new ArrayList<>();

        try {
            // Попытка 1: Через UDP сокет (быстрее, не требует установки соединения)
            try (DatagramSocket socket = new DatagramSocket()) {
                socket.connect(InetAddress.getByName("8.8.8.8"), 53);
                InetAddress localAddr = socket.getLocalAddress();
                if (isValidLocalAddress(localAddr)) {
                    candidates.add(localAddr.getHostAddress());
                }
            }

            // Попытка 2: Через TCP сокет (более надежно)
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress("8.8.4.4", 53), 2000);
                InetAddress localAddr = socket.getLocalAddress();
                if (isValidLocalAddress(localAddr)) {
                    String ip = localAddr.getHostAddress();
                    if (!candidates.contains(ip)) {
                        candidates.add(ip);
                    }
                }
            }

            // Попытка 3: Анализ всех сетевых интерфейсов
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();
                if (ni.isUp() && !ni.isLoopback() && !ni.isVirtual() &&
                        ni.supportsMulticast() && !ni.isPointToPoint()) {

                    Enumeration<InetAddress> addresses = ni.getInetAddresses();
                    while (addresses.hasMoreElements()) {
                        InetAddress addr = addresses.nextElement();
                        if (isValidLocalAddress(addr)) {
                            String ip = addr.getHostAddress();
                            if (!candidates.contains(ip)) {
                                candidates.add(ip);
                            }
                        }
                    }
                }
            }

        } catch (Exception e) {
            e.printStackTrace();
        }

        // Выбор наилучшего кандидата
        if (!candidates.isEmpty()) {
            // Приоритет: IPv4, не из CGNAT диапазона, не APIPA
            for (String ip : candidates) {
                if (ip.startsWith("192.168.") || ip.startsWith("10.")) {
                    return ip; // Наиболее частые случаи домашних сетей
                }
            }
            return candidates.get(0); // Первый подходящий
        }

        return "127.0.0.1"; // Fallback
    }

    private static boolean isValidLocalAddress(InetAddress addr) {
        if (addr == null || addr.isLoopbackAddress() || addr.isAnyLocalAddress()) {
            return false;
        }

        if (addr instanceof Inet4Address) {
            String ip = addr.getHostAddress();
            // Исключаем специальные адреса
            return !ip.startsWith("169.254.") && // APIPA/Link-local
                    !ip.startsWith("0.") &&
                    !ip.equals("255.255.255.255");
        }

        return true;
    }

    /**
     * Проверяет, что IP действительно ассоциирован с устройством
     * и используется для маршрутизации
     */
    public static boolean verifyIPRouting(String ip) {
        try {
            InetAddress addr = InetAddress.getByName(ip);

            // Проверка 1: Адрес принадлежит локальному интерфейсу
            NetworkInterface ni = NetworkInterface.getByInetAddress(addr);
            if (ni == null || !ni.isUp()) {
                System.out.println("IP не найден на активных интерфейсах");
                return false;
            }

            // Проверка 2: Можно привязать сокет к этому адресу
            try (ServerSocket ss = new ServerSocket()) {
                ss.bind(new InetSocketAddress(addr, 0));
                int port = ss.getLocalPort();

                // Проверка 3: Можно подключиться к внешнему ресурсу через этот адрес
                try (Socket socket = new Socket()) {
                    socket.bind(new InetSocketAddress(addr, 0));
                    socket.connect(new InetSocketAddress("8.8.8.8", 53), 2000);
                    return socket.isConnected();
                }
            }

        } catch (Exception e) {
            return false;
        }
    }

    public static void main(String[] args) {
        System.out.println("Поиск активного локального IP...\n");

        String activeIP = getActiveLocalIP();
        System.out.println("Определен активный IP: " + activeIP);

        System.out.println("\nПроверка маршрутизации для этого IP:");
        boolean isValid = verifyIPRouting(activeIP);
        System.out.println("IP " + activeIP + " корректно настроен: " +
                (isValid ? "ДА" : "НЕТ"));

        if (!isValid) {
            System.out.println("\nАльтернативные варианты:");
            try {
                Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
                while (interfaces.hasMoreElements()) {
                    NetworkInterface ni = interfaces.nextElement();
                    if (ni.isUp() && !ni.isLoopback()) {
                        Enumeration<InetAddress> addresses = ni.getInetAddresses();
                        while (addresses.hasMoreElements()) {
                            InetAddress addr = addresses.nextElement();
                            if (addr instanceof Inet4Address) {
                                System.out.println("- " + addr.getHostAddress() +
                                        " на интерфейсе " + ni.getDisplayName());
                            }
                        }
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }
}
