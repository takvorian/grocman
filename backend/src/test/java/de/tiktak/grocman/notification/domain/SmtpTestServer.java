package de.tiktak.grocman.notification.domain;

import static org.awaitility.Awaitility.await;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import org.jspecify.annotations.Nullable;

/**
 * A mail server on this machine that answers as a test wants, for what GreenMail cannot do: refuse, hang, speak TLS
 * with a certificate of the test. It accepts every mail unless {@link #reply} says otherwise.
 */
public final class SmtpTestServer implements AutoCloseable {

    /** As a reply: the server says nothing any more, but keeps the connection. */
    public static final String SILENCE = "silence";
    /** As a reply: the server ends the connection. */
    public static final String HANG_UP = "hang up";
    /** As a reply: one line after the other, without end, each well within a time limit for a single step. */
    public static final String ENDLESS = "endless";
    /** The "command" the greeting answers. */
    public static final String GREETING = "GREETING";

    private static final long PAUSE_MILLIS = 20;
    private static final Duration WAIT = Duration.ofSeconds(30);

    private final ServerSocket listener;
    private final @Nullable SSLContext tls;
    private final boolean tlsFromTheStart;
    private final Map<String, String> replies = new ConcurrentHashMap<>();
    private final List<String> commands = new CopyOnWriteArrayList<>();
    private final CountDownLatch closed = new CountDownLatch(1);
    private final CountDownLatch clientGone = new CountDownLatch(1);
    private final List<Socket> clients = new CopyOnWriteArrayList<>();

    /** @param tls certificate for STARTTLS or TLS; {@code null}: no encryption */
    public SmtpTestServer(@Nullable SSLContext tls, boolean tlsFromTheStart) throws IOException {
        this.listener = new ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"));
        this.tls = tls;
        this.tlsFromTheStart = tlsFromTheStart;
        reply(GREETING, "220 ready");
        reply("EHLO", "250-hello\r\n250 AUTH PLAIN");
        reply("STARTTLS", "220 go on");
        reply("AUTH", "235 welcome");
        reply("DATA", "354 go on");
        reply(".", "250 accepted");
        reply("RSET", "250 forgotten");
        reply("QUIT", "221 bye");
        Thread.ofVirtual().start(this::acceptAll);
    }

    /** @param command the first word of a command, or a whole line such as {@code RCPT TO:<...>} for this one only */
    public SmtpTestServer reply(String command, String reply) {
        replies.put(command, reply);
        return this;
    }

    public int port() {
        return listener.getLocalPort();
    }

    /** The commands and lines received, in their order. */
    public List<String> commands() {
        return List.copyOf(commands);
    }

    /** Waits until a client has sent a line that begins like this. */
    public void awaitCommand(String start) {
        await().atMost(WAIT).until(() -> commands.stream().anyMatch(line -> line.startsWith(start)));
    }

    /** Waits until a client left alone with {@link #SILENCE} has closed its connection. */
    public boolean clientLeft(long seconds) throws InterruptedException {
        return clientGone.await(seconds, TimeUnit.SECONDS);
    }

    private void acceptAll() {
        while (!listener.isClosed()) {
            try {
                Socket client = listener.accept();
                clients.add(client);
                Thread.ofVirtual().start(() -> serve(client));
            } catch (IOException stopped) {
                return;
            }
        }
    }

    private void serve(Socket client) {
        try (client) {
            converse(tlsFromTheStart ? encrypted(client) : client, !tlsFromTheStart);
        } catch (IOException gone) {
            // the client closed the connection
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    private void converse(Socket client, boolean greet) throws IOException, InterruptedException {
        if ((greet || tlsFromTheStart) && !answer(client, GREETING)) {
            return;
        }
        readCommands(client);
    }

    private void readCommands(Socket client) throws IOException, InterruptedException {
        BufferedReader input = new BufferedReader(
                new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
        String line = input.readLine();
        while (line != null) {
            commands.add(line);
            String command = line.equals(".") || replies.containsKey(line) ? line
                    : line.split(" ")[0].toUpperCase(Locale.ROOT);
            boolean known = replies.containsKey(command) || command.equals("MAIL") || command.equals("RCPT");
            if (known && !answer(client, command)) {
                return;
            }
            if (command.equals("STARTTLS") && tls != null) {
                readCommands(encrypted(client));
                return;
            }
            line = input.readLine();
        }
    }

    /** @return whether the conversation goes on */
    private boolean answer(Socket client, String command) throws IOException, InterruptedException {
        String reply = replies.getOrDefault(command, "250 ok");
        OutputStream output = client.getOutputStream();
        switch (reply) {
            case SILENCE -> awaitEnd(client);
            case HANG_UP -> {
                return false;
            }
            case ENDLESS -> {
                while (closed.getCount() > 0) {
                    send(output, "250-still here");
                    Thread.sleep(PAUSE_MILLIS);
                }
            }
            default -> send(output, reply);
        }
        return true;
    }

    private void awaitEnd(Socket client) throws IOException {
        try {
            client.getInputStream().transferTo(OutputStream.nullOutputStream());
        } finally {
            clientGone.countDown();
        }
    }

    private static void send(OutputStream output, String line) throws IOException {
        output.write((line + "\r\n").getBytes(StandardCharsets.UTF_8));
        output.flush();
    }

    private SSLSocket encrypted(Socket client) throws IOException {
        SSLSocket encrypted = (SSLSocket) tls.getSocketFactory().createSocket(client, null, client.getPort(), true);
        encrypted.setUseClientMode(false);
        encrypted.startHandshake();
        return encrypted;
    }

    @Override
    public void close() throws IOException {
        closed.countDown();
        listener.close();
        for (Socket client : clients) {
            client.close();
        }
    }
}
