import javax.net.ssl.*;
import java.net.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;

/** Real loopback TLS checks; no production client, installer, host DNS or trust changes. */
public class LabHttpsServerSelfTest {
    static SSLContext context(Path trust,char[] password)throws Exception {
        var keys=KeyStore.getInstance("PKCS12");try(var in=Files.newInputStream(trust)){keys.load(in,password);}
        var managers=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());managers.init(keys);
        var context=SSLContext.getInstance("TLS");context.init(null,managers.getTrustManagers(),null);return context;
    }
    static String get(SSLContext context,int port,String peer,String host,String path)throws Exception {
        try(var transport=new Socket(InetAddress.getLoopbackAddress(),port);
            var socket=(SSLSocket)context.getSocketFactory().createSocket(transport,peer,port,true)) {
            socket.setSoTimeout(5000);
            var parameters=socket.getSSLParameters();parameters.setEndpointIdentificationAlgorithm("HTTPS");socket.setSSLParameters(parameters);
            socket.startHandshake();
            socket.getOutputStream().write(("GET "+path+" HTTP/1.1\r\nHost: "+host+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(),StandardCharsets.ISO_8859_1);
        }
    }
    public static void main(String[] args)throws Exception {
        Path tls=Path.of(args[0]),out=Path.of(args[1]);Files.createDirectory(out);
        char[] password=System.getenv("COOKIECORE_LAB_TLS_PASSWORD").toCharArray();
        Path meta=Files.createDirectory(out.resolve("metadata"));Files.writeString(meta.resolve("release.json"),"lab-json");Files.write(meta.resolve("release.sig"),new byte[64]);
        Path exe=out.resolve("fixture.exe");Files.write(exe,new byte[]{1,2,3,4});
        var client=context(tls.resolve("client-trust.p12"),password);int checks=0;
        for(String fault:Arrays.asList("normal","corrupt-exe","truncated-exe","http-error","disconnect")) {
            var server=LabHttpsServer.start(new InetSocketAddress(InetAddress.getLoopbackAddress(),0),tls.resolve("server.p12"),password,meta,"1.0.193",exe,out.resolve(fault+".log"),fault);
            try {
                int port=server.getAddress().getPort();
                String path="/ethemkalayci/cookie-core/releases/download/v1.0.193/CookieCore-Setup-1.0.193-x64.exe";
                String reply=get(client,port,"github.com","github.com",path);
                if(fault.equals("normal") && !reply.endsWith("\1\2\3\4"))throw new AssertionError("Normal payload");
                if(fault.equals("corrupt-exe") && !reply.endsWith("\0\2\3\4"))throw new AssertionError("Corrupt payload");
                if(fault.equals("truncated-exe") && !reply.endsWith("\1\2\3"))throw new AssertionError("Truncated payload");
                if(fault.equals("http-error") && !reply.startsWith("HTTP/1.1 503"))throw new AssertionError("HTTP failure");
                if(fault.equals("disconnect") && !reply.isEmpty())throw new AssertionError("Disconnect");
                checks++;
                if(fault.equals("normal")) {
                    if(!get(client,port,"github.com","github.com","/ethemkalayci/cookie-core/releases/latest/download/release.json").endsWith("lab-json"))throw new AssertionError("Metadata route");checks++;
                    if(!get(client,port,"github.com","github.com","/outside").startsWith("HTTP/1.1 404"))throw new AssertionError("Route allowlist");checks++;
                    if(!get(client,port,"github.com","unexpected.test",path).startsWith("HTTP/1.1 421"))throw new AssertionError("Host allowlist");checks++;
                    try {get(client,port,"unexpected.test","github.com",path);throw new AssertionError("Hostname verification bypassed");}catch(SSLHandshakeException expected){checks++;}
                    try {get(SSLContext.getDefault(),port,"github.com","github.com",path);throw new AssertionError("Lab certificate trusted globally");}catch(SSLHandshakeException expected){checks++;}
                }
            } finally {server.stop(0);}
        }
        Files.writeString(out.resolve("result.txt"),"PASS: "+checks+" loopback TLS/route/fault checks; hostname and trust enforced. NOT installed updater E2E.\n");
        System.out.print(Files.readString(out.resolve("result.txt")));
    }
}
