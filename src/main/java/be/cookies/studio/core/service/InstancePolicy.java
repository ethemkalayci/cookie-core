package be.cookies.studio.core.service;

import be.cookies.studio.core.model.LocalInstance;

import java.io.IOException;

public record InstancePolicy(boolean personal) {
    public static InstancePolicy of(LocalInstance instance) {
        return new InstancePolicy(instance.official() == null);
    }

    public boolean writable(InstanceContentService.Kind kind) {
        return personal || kind != InstanceContentService.Kind.MODS;
    }

    public void requirePersonal() throws IOException {
        if (!personal) throw new IOException("Cette instance est gérée par Cookies Studio.");
    }

    public void requireWrite(InstanceContentService.Kind kind) throws IOException {
        if (!writable(kind)) requirePersonal();
    }
}
