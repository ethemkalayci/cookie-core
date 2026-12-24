import com.sun.net.httpserver.*;
import javax.net.ssl.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.KeyStore;
import java.time.Instant;
import java.util.concurrent.Executors;

/** Lab-only server. Never compiled into Cookie Core. Does not modify DNS or system trust. */
public final class LabHttpsServer {
    static HttpsServer start(InetSocketAddress address, Path store, char[] password, Path metadata,
                             String version, Path exe, Path log, String defaultFault) throws Exception {
        if (!Files.readString(store.resolveSibling("EPHEMERAL-LAB-TLS.txt")).startsWith("COOKIECORE EPHEMERAL LAB TLS"))
            throw new SecurityException("Dedicated lab TLS marker required");
        if (!version.matches("[1-9][0-9]{0,2}\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,4})"))
            throw new IllegalArgumentException("Stable fixture version required");
        if (!java.util.Set.of("normal","corrupt-exe","truncated-exe","http-error","disconnect").contains(defaultFault))
            throw new IllegalArgumentException("Unknown fault");
        var keys=KeyStore.getInstance("PKCS12");
        try(var in=Files.newInputStream(store)){keys.load(in,password);}
        var manager=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());manager.init(keys,password);
        var tls=SSLContext.getInstance("TLS");tls.init(manager.getKeyManagers(),null,null);
        var server=HttpsServer.create(address,0);server.setHttpsConfigurator(new HttpsConfigurator(tls));
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        String prefix="/ethemkalayci/cookie-core/releases/";
        server.createContext("/",exchange->{
            String path=exchange.getRequestURI().toString();int code=404;
            Path control=log.resolveSibling("fault.txt");
            String fault=Files.exists(control) ? Files.readString(control).trim() : defaultFault;
            if (!java.util.Set.of("normal","corrupt-exe","truncated-exe","http-error","disconnect","interrupted-exe","slow-exe").contains(fault)) {
                exchange.sendResponseHeaders(503,-1); exchange.close(); return;
            }
            exchange.getResponseHeaders().set("Connection", "close");
            try {
                if(!"GET".equals(exchange.getRequestMethod())){code=405;exchange.sendResponseHeaders(code,-1);return;}
                if(!"github.com".equals(exchange.getRequestHeaders().getFirst("Host"))){code=421;exchange.sendResponseHeaders(code,-1);return;}
                Path file=null;boolean payload=false;
                if(path.equals(prefix+"latest/download/release.json"))file=metadata.resolve("release.json");
                if(path.equals(prefix+"latest/download/release.sig"))file=metadata.resolve("release.sig");
                if(path.equals(prefix+"download/v"+version+"/CookieCore-Setup-"+version+"-x64.exe")){file=exe;payload=true;}
                if(file==null){exchange.sendResponseHeaders(code,-1);return;}
                if(fault.equals("http-error")){code=503;exchange.sendResponseHeaders(code,-1);return;}
                if(fault.equals("disconnect")){code=0;return;}
                code=200;long length=Files.size(file);exchange.sendResponseHeaders(code,payload && fault.equals("truncated-exe") ? length-1 : length);
                try(var in=Files.newInputStream(file);var out=exchange.getResponseBody()) {
                    byte[] buffer=new byte[65536];long sent=0;int n;
                    while((n=in.read(buffer))!=-1){
                        if(payload && fault.equals("corrupt-exe") && sent==0)buffer[0]^=1;
                        if(payload && fault.equals("truncated-exe") && sent+n>=length){int part=Math.max(0,n-1);out.write(buffer,0,part);break;}
                        out.write(buffer,0,n);sent+=n;
                        if(payload && fault.equals("interrupted-exe") && sent>=1048576)break;
                        if(payload && fault.equals("slow-exe"))java.util.concurrent.locks.LockSupport.parkNanos(50_000_000);
                    }
                }
            } catch(IOException closed) { /* Expected for disconnect/truncation fixtures. */ }
            finally {
                exchange.close();
                synchronized(LabHttpsServer.class){
                    Files.writeString(log,Instant.now()+" "+code+" "+exchange.getRequestMethod()+" "+path+" fault="+fault+"\n",
                            StandardOpenOption.CREATE,StandardOpenOption.APPEND);
                }
            }
        });
        server.start();return server;
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=8)throw new IllegalArgumentException("BIND PORT LAB_TLS_P12 METADATA VERSION EXE NEW_LOG FAULT");
        var address=InetAddress.getByName(args[0]);
        if(!address.isLoopbackAddress() && !address.isSiteLocalAddress())throw new SecurityException("Bind only to loopback or an isolated private lab address");
        Path log=Path.of(args[6]);Files.createFile(log);
        String password=System.getenv("COOKIECORE_LAB_TLS_PASSWORD");
        if(password==null)throw new IllegalArgumentException("Lab TLS password environment required");
        var server=start(new InetSocketAddress(address,Integer.parseInt(args[1])),Path.of(args[2]),password.toCharArray(),
                Path.of(args[3]),args[4],Path.of(args[5]),log,args[7]);
        System.out.println("LAB ONLY HTTPS port="+server.getAddress().getPort()+"; DNS and trust provisioning remain external");
        Runtime.getRuntime().addShutdownHook(new Thread(()->server.stop(0)));
        while (!Files.exists(log.resolveSibling("STOP"))) Thread.sleep(500);
        server.stop(0);
    }
}
