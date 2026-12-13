package com.aijudge.judge;

import com.aijudge.judge.DockerJudgeExecutor.Response;
import com.aijudge.judge.JudgeExecutor.*;
import java.io.*;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.*;

/** One connection per submission. Compile locally on the worker and never transport the binary. */
final class JudgePipe {
    private static final int VERSION = 0x434C4A01; // CLJ, protocol 1
    private static final int PROBE = 0, SUBMIT = 1;
    private static final int INPUT = 65536 * 3, OUTPUT = 3 * 1024 * 1024;
    private static final ScheduledThreadPoolExecutor TIMER =
            new ScheduledThreadPoolExecutor(1, Thread.ofPlatform().daemon().factory());
    static { TIMER.setRemoveOnCancelPolicy(true); }

    private final SocketChannel socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private ScheduledFuture<?> timeout;

    JudgePipe(SocketChannel socket) {
        this.socket = socket;
        in = new DataInputStream(Channels.newInputStream(socket));
        out = new DataOutputStream(Channels.newOutputStream(socket));
    }

    private void deadline(int seconds) {
        cancel();
        timeout = TIMER.schedule(() -> {
            try { socket.close(); } catch (IOException ignored) {}
        }, seconds, TimeUnit.SECONDS);
    }

    void cancel() {
        if (timeout != null) timeout.cancel(false);
    }

    static void probe(String path, String image) throws IOException {
        try (var channel = SocketChannel.open(StandardProtocolFamily.UNIX)) {
            var pipe = new JudgePipe(channel);
            try { pipe.connect(path); pipe.handshake(image, PROBE); }
            finally { pipe.cancel(); }
        }
    }

    private void connect(String path) throws IOException {
        deadline(8);
        var address = UnixDomainSocketAddress.of(path);
        if (!address.getPath().isAbsolute()) throw new IOException("必须使用绝对路径");
        socket.connect(address);
    }

    private void handshake(String image, int action) throws IOException {
        out.writeInt(VERSION);
        out.writeByte(action);
        if (in.readInt() != VERSION || !image.equals(read(512))) throw new IOException("判题协议或镜像版本不一致");
    }

    static Result execute(String path, String image, Snapshot snapshot, String source, Runnable running)
            throws IOException {
        try (var channel = SocketChannel.open(StandardProtocolFamily.UNIX)) {
            var pipe = new JudgePipe(channel);
            try {
                pipe.connect(path);
                return pipe.submit(snapshot,source,running,image);
            } finally { pipe.cancel(); }
        }
    }

    Result submit(Snapshot s, String source, Runnable running, String image) throws IOException {
        deadline(8);
        handshake(image,SUBMIT);
        deadline(45);
        out.writeInt(s.problem().timeLimitMs());
        out.writeInt(s.problem().memoryMb());
        out.writeInt(s.cases().size());
        write(source,INPUT);
        var verdict = read(8);
        String env = image+" GCC "+read(128)+" -std=c++17 -O2";
        if (verdict.equals("CE")) return JudgeExecutor.noExecution(s,env,"CE",read(INPUT));
        if (!verdict.equals("OK")) throw new IOException("编译失败");
        running.run();
        var trials = new ArrayList<Trial>();
        for (var c : s.cases()) {
            deadline(45);
            write(c.inputData(),INPUT);
            var r = new Response(read(8),read(OUTPUT),in.readLong(),in.readLong(),"");
            trials.add(DockerJudgeExecutor.trial(c,r));
        }
        return JudgeExecutor.compiled(s,env,trials);
    }

    static void serve(SocketChannel socket, String image, DockerJudgeExecutor docker) throws Exception {
        var pipe = new JudgePipe(socket);
        try { pipe.handle(image,docker); }
        finally { pipe.cancel(); }
    }

    private void handle(String image, DockerJudgeExecutor docker) throws Exception {
        deadline(8);
        if (in.readInt() != VERSION) throw new IOException("判题协议不一致");
        int action = in.readUnsignedByte();
        if (action != PROBE && action != SUBMIT) throw new IOException("判题请求无效");
        out.writeInt(VERSION);
        write(image,512);
        if (action == PROBE) return;

        int time = in.readInt(), memory = in.readInt(), count = in.readInt();
        if (time < 100 || time > 10000 || memory < 64 || memory > 512 || count < 1 || count > 100)
            throw new IOException("判题参数超出限制");
        String source = text();
        if (source.isBlank()) throw new IOException("空源码");
        deadline(45);
        var compile = docker.invoke("compile",source,"",15000,768);
        write(compile.verdict(),8);
        write(compile.compiler(),128);
        if ("CE".equals(compile.verdict())) {
            write(compile.data(),INPUT);
            return;
        }
        if (!"OK".equals(compile.verdict())) throw new IOException("判题编译环境异常");
        for (int i=0; i<count; i++) {
            deadline(12);
            var input = text();
            deadline(45);
            var r = docker.invoke("run",input,compile.data(),time,memory);
            write(r.verdict(),8);
            write(r.data(),OUTPUT);
            out.writeLong(r.elapsedMs());
            out.writeLong(r.memoryKb());
        }
    }

    private String text() throws IOException {
        String s = read(INPUT);
        if (s.length() > 65536) throw new IOException("判题文本过长");
        return s;
    }

    private String read(int max) throws IOException {
        int size = in.readInt();
        if (size < 0 || size > max) throw new IOException("判题数据长度无效");
        byte[] buf = new byte[size];
        in.readFully(buf);
        return new String(buf, StandardCharsets.UTF_8);
    }

    private void write(String value, int max) throws IOException {
        byte[] buf = value.getBytes(StandardCharsets.UTF_8);
        if (buf.length > max) throw new IOException("判题数据过长");
        out.writeInt(buf.length);
        out.write(buf);
    }
}
