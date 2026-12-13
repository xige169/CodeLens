package com.aijudge.llm;

import com.aijudge.config.Settings.LlmMode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static com.aijudge.common.Errors.require;

@Service
public class ModelSettings {
    public record View(long revision, LlmMode mode, String baseUrl, String model, boolean hasKey) {}
    public record Change(Long revision, LlmMode mode, String baseUrl, String model, String apiKey) {
        @Override public String toString() { return "Model settings [redacted]"; }
    }
    private record Row(View view, byte[] encrypted) {}
    private final JdbcTemplate db;
    private final SecureRandom random = new SecureRandom();
    private final Path file;

    public ModelSettings(JdbcTemplate db, @Value("${app.model-key-file:${user.home}/.codelens/model.key}") Path file) {
        this.db=db;
        this.file=file.toAbsolutePath();
    }

    private Row read(boolean lock) {
        return db.queryForObject("SELECT * FROM model_settings WHERE id=1"+(lock?" FOR UPDATE":""),
                (rs,n) -> {
                    var key=rs.getBytes("encrypted_key");
                    return new Row(new View(rs.getLong("revision"),LlmMode.valueOf(rs.getString("mode")),
                            rs.getString("base_url"),rs.getString("model_name"),key!=null),key);
                });
    }

    public View view() { return read(false).view(); }
    public LlmMode lockMode() { return read(true).view().mode(); }

    // Authenticate the destination with the secret. A changed URL always needs a new credential.
    private byte[] crypt(boolean encrypt, String url, byte[] input) {
        try {
            if (encrypt && !Files.exists(file)) {
                Files.createDirectories(file.getParent());
                if (file.getFileSystem().supportedFileAttributeViews().contains("posix"))
                    Files.createFile(file,PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
                else Files.createFile(file);
                byte[] master=new byte[32];
                random.nextBytes(master);
                Files.write(file,master);
            }
            var key=new SecretKeySpec(Files.readAllBytes(file),"AES");
            var cipher=Cipher.getInstance("AES/GCM/NoPadding");
            byte[] nonce=Arrays.copyOf(input,12);
            if (encrypt) random.nextBytes(nonce);
            cipher.init(encrypt?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,nonce));
            cipher.updateAAD(url.getBytes(StandardCharsets.UTF_8));
            if (!encrypt) return cipher.doFinal(input,12,input.length-12);
            byte[] output=Arrays.copyOf(nonce,12+cipher.getOutputSize(input.length));
            cipher.doFinal(input,0,input.length,output,12);
            return output;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"密钥文件不可用，请检查服务端权限或重新配置密钥");
        }
    }

    private static void conflict(String message) {
        throw new ResponseStatusException(HttpStatus.CONFLICT,message);
    }

    private View validate(Change change, Row old, boolean testing) {
        require(change.revision()!=null && change.mode()!=null,"缺少配置版本或模式");
        if (change.revision()!=old.view().revision()) conflict("配置已更新，请刷新页面后重试");
        String url=Objects.toString(change.baseUrl(),"").strip().replaceAll("/+$","");
        String model=Objects.toString(change.model(),"").strip();
        boolean supplied=change.apiKey()!=null && !change.apiKey().isBlank();
        if (!testing && change.mode()==LlmMode.MOCK && url.isEmpty() && model.isEmpty() && !supplied)
            return new View(change.revision()+1,LlmMode.MOCK,"","",false);
        require(url.length()<=512 && !model.isBlank() && model.length()<=180 && model.chars().noneMatch(Character::isISOControl),
                "请填写服务地址与模型名称");
        URI uri;
        try { uri=URI.create(url); }
        catch (IllegalArgumentException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"服务地址格式错误"); }
        require(uri.getHost()!=null && uri.getUserInfo()==null && uri.getQuery()==null && uri.getFragment()==null
                && uri.getPort()!=0 && uri.getPort()<=65535 && !url.endsWith("/chat/completions")
                && ("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme())
                && Set.of("localhost","127.0.0.1","[::1]").contains(uri.getHost()))),
                "请填写 HTTPS 服务根地址，本机可用 HTTP，请勿包含凭据、参数或 /chat/completions");
        if (supplied) require(change.apiKey().matches("[!-~]{1,4096}"),"API Key 格式不正确");
        else require(old.view().hasKey() && url.equals(old.view().baseUrl()),"首次配置或更换服务地址须填写 API Key");
        return new View(change.revision()+1,change.mode(),url,model,true);
    }

    @Transactional
    public View save(Change change) {
        var old=read(true);
        var next=validate(change,old,false);
        // Enqueue takes the same singleton lock. A pending job must never switch providers.
        if (!db.queryForList("SELECT id FROM evaluation WHERE status IN ('PENDING','COMPILING','RUNNING','EVALUATING') LIMIT 1 FOR UPDATE").isEmpty())
            conflict("仍有评测正在处理，请等待队列完成后保存");
        byte[] key=null;
        if (next.hasKey()) {
            if (change.apiKey()==null || change.apiKey().isBlank()) {
                crypt(false,next.baseUrl(),old.encrypted());
                key=old.encrypted();
            } else key=crypt(true,next.baseUrl(),change.apiKey().getBytes(StandardCharsets.UTF_8));
        }
        db.update("UPDATE model_settings SET revision=?,mode=?,base_url=?,model_name=?,encrypted_key=? WHERE id=1",
                next.revision(),next.mode().name(),next.baseUrl(),next.model(),key);
        return next;
    }

    public String reveal(long revision) {
        var row=read(false);
        if (row.view().revision()!=revision) conflict("配置已更新，请刷新页面后重试");
        require(row.view().hasKey(),"尚未配置密钥");
        return new String(crypt(false,row.view().baseUrl(),row.encrypted()),StandardCharsets.UTF_8);
    }

    public OpenAiCompatibleClient client(Change test) {
        var row=read(false);
        var v=test==null ? row.view() : validate(test,row,true);
        require(test!=null || v.mode()==LlmMode.ONLINE,"未启用在线模型");
        String key=test!=null && test.apiKey()!=null && !test.apiKey().isBlank() ? test.apiKey()
                : new String(crypt(false,v.baseUrl(),row.encrypted()),StandardCharsets.UTF_8);
        return new OpenAiCompatibleClient(v.baseUrl(),key);
    }
}
