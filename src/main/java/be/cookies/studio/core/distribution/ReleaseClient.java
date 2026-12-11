package be.cookies.studio.core.distribution;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.Set;
import java.util.function.DoubleConsumer;

/** HTTPS only, explicit GitHub redirect allowlist, read/connect and total deadlines. */
public final class ReleaseClient {
    private static final Set<String> HOSTS=Set.of("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com");
    static void validate(URI uri) {
        if(!"https".equals(uri.getScheme()) || !HOSTS.contains(uri.getHost()) || uri.getUserInfo()!=null
                || uri.getPort()!=-1 || uri.getFragment()!=null)throw new SecurityException("Unexpected download host");
    }
    public byte[] metadata(String name) throws Exception {
        var out=new ByteArrayOutputStream();
        transfer(URI.create(Release.REPOSITORY+"/releases/latest/download/"+name),out,16384,Duration.ofSeconds(45),p->{});
        return out.toByteArray();
    }
    public void download(Release release, Path directory, DoubleConsumer progress) throws Exception {
        if(Files.getFileStore(directory).getUsableSpace()<release.size()*3+256L*1024*1024)throw new IOException("Espace disque insuffisant");
        Path partial=directory.resolve("installer.part"), ready=directory.resolve("installer.exe");
        try(var out=Files.newOutputStream(partial,StandardOpenOption.CREATE_NEW)) {
            long received=transfer(release.url(),out,release.size(),Duration.ofMinutes(15),progress);
            if(received!=release.size())throw new IOException("Truncated installer");
        }
        release.verifyFile(partial);
        Files.move(partial,ready,StandardCopyOption.ATOMIC_MOVE);
    }
    static long transfer(URI initial, OutputStream out, long limit, Duration timeout, DoubleConsumer progress) throws Exception {
        return transfer(initial,out,limit,timeout,progress,u -> (HttpURLConnection)u.toURL().openConnection());
    }
    private static void checkDeadline(long deadline) throws IOException {
        if(Thread.currentThread().isInterrupted() || System.nanoTime()-deadline>=0)throw new IOException("Download deadline");
    }
    @FunctionalInterface interface ConnectionFactory { HttpURLConnection open(URI uri) throws IOException; }
    static long transfer(URI initial, OutputStream out, long limit, Duration timeout, DoubleConsumer progress, ConnectionFactory factory) throws Exception {
        URI uri=initial; long deadline=System.nanoTime()+timeout.toNanos();
        for(int redirect=0;redirect<6;redirect++) {
            checkDeadline(deadline);
            validate(uri);
            var c=factory.open(uri);
            c.setInstanceFollowRedirects(false); c.setConnectTimeout(10000); c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent","CookieCore-Updater/1"); c.setRequestProperty("Accept-Encoding","identity");
            try {
                int code=c.getResponseCode();
                checkDeadline(deadline);
                if(code==301||code==302||code==303||code==307||code==308) {
                    String location=c.getHeaderField("Location"); if(location==null)throw new IOException("Missing redirect");
                    uri=uri.resolve(location); continue;
                }
                if(code!=200)throw new IOException("HTTP "+code);
                if(c.getContentLengthLong()>limit)throw new IOException("Download too large");
                long total=0, lastProgress=0;
                try(var in=c.getInputStream()) { byte[] b=new byte[65536]; int n;
                    while((n=in.read(b))!=-1) {
                        checkDeadline(deadline);
                        total+=n; if(total>limit)throw new IOException("Download too large");
                        out.write(b,0,n);
                        if(System.nanoTime()-lastProgress>200_000_000L){progress.accept((double)total/limit);lastProgress=System.nanoTime();}
                    }
                }
                checkDeadline(deadline);
                progress.accept(1); return total;
            } finally { c.disconnect(); }
        }
        throw new IOException("Too many redirects");
    }
}
