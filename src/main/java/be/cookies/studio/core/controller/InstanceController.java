package be.cookies.studio.core.controller;

import be.cookies.studio.core.model.*;
import be.cookies.studio.core.service.*;
import be.cookies.studio.core.service.InstanceContentService.Kind;
import be.cookies.studio.core.service.InstanceFilesView.Section;
import be.cookies.studio.core.ui.*;

import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;

public final class InstanceController {
    @FXML private ScrollPane scroll;
    @FXML private VBox page;
    private final InstanceManager manager;
    private final boolean background;
    private boolean personal, busy;
    private final Label status = label("", "muted");
    private final ProgressBar progress = new ProgressBar();
    private final VBox body = new VBox(18);
    private final TextField search = new TextField();
    private final ComboBox<String> filter = new ComboBox<>(), sort = new ComboBox<>();
    private final TilePane grid = new TilePane(18, 18);
    private final Label empty = label("", "library-empty");
    private final Button cancel = new Button("Annuler");
    private final Map<String, LocalInstance> locals = new LinkedHashMap<>();
    private final Map<String, OfficialInstance> catalog = new LinkedHashMap<>();
    private Consumer<String> artwork = path -> {};
    private Consumer<Runnable> account;
    private Runnable onLaunched = () -> {};
    private String current;
    private InstanceContentsPane contents;
    private int generation;
    private volatile boolean cancelled;
    private Button primary;
    private javafx.animation.Timeline gamePoll;
    private boolean polling;
    private boolean launching;
    private long loadSequence;
    private String notice = "";

    private static String key(OfficialInstance i) {
        return "cookiecore-official-" + i.getId();
    }

    public InstanceController() {
        this(true);
    }

    InstanceController(boolean background) {
        this(background, new InstanceManager());
    }

    InstanceController(boolean background, InstanceManager manager) {
        this.background = background;
        this.manager = manager;
    }

    public void setArtworkConsumer(Consumer<String> consumer) {
        artwork = consumer;
        consumer.accept(null);
    }

    public void setAccountRequest(Consumer<Runnable> consumer) {
        account = consumer;
    }

    public void setOnLaunched(Runnable action) {
        onLaunched = action;
    }

    private Window owner() {
        return scroll.getScene().getWindow();
    }

    private static Label label(String text, String style) {
        var l = new Label(text);
        l.getStyleClass().add(style);
        l.setWrapText(true);
        l.setMinWidth(0);
        return l;
    }

    private static Button button(String text, Runnable action) {
        var b = new Button(text);
        b.setOnAction(e -> action.run());
        b.setWrapText(true);
        return b;
    }

    private static void item(MenuButton menu, String title, Runnable action) {
        var m = new MenuItem(title);
        m.setOnAction(e -> action.run());
        menu.getItems().add(m);
    }

    private static void visible(Node node, boolean value) {
        node.setVisible(value);
        node.setManaged(value);
    }

    private static FlowPane line(Node... nodes) {
        var flow = new FlowPane(10, 10, nodes);
        flow.setAlignment(Pos.CENTER_LEFT);
        flow.setMinWidth(0);
        return flow;
    }

    @FXML
    private void initialize() {
        personal = "personal".equals(page.getUserData());
        page.getChildren().addAll(status, progress, cancel, body);
        body.setMinWidth(0);
        ViewSupport.collapseWhenEmpty(status);
        ViewSupport.rounded(progress, 8);
        progress.setMaxWidth(Double.MAX_VALUE);
        visible(progress, false);
        visible(cancel, false);
        cancel.setOnAction(
                e -> {
                    cancelled = true;
                    cancel.setDisable(true);
                });
        if (!personal) initializeStudio();
        search.setPromptText("Rechercher par nom ou version…");
        search.setPrefWidth(246);
        filter.getItems().add("Tous les types");
        for (var loader : ModLoader.values()) filter.getItems().add(loader.name());
        filter.getSelectionModel().selectFirst();
        sort.getItems().setAll("Par défaut", "Nom A–Z", "Nom Z–A", "Version Minecraft");
        sort.getSelectionModel().selectFirst();
        search.textProperty().addListener((o, a, b) -> render());
        sort.setOnAction(e -> render());
        filter.setOnAction(e -> render());
        grid.setMinWidth(0);
        grid.setId("instancesGrid");
        grid.setPrefColumns(3);
        grid.prefTileWidthProperty()
                .bind(
                        javafx.beans.binding.Bindings.createDoubleBinding(
                                () -> {
                                    double width = Math.max(240, grid.getWidth());
                                    int columns = Math.max(1, (int) ((width + 18) / 316));
                                    return (width + 18) / columns - 18;
                                },
                                grid.widthProperty()));
        page.sceneProperty()
                .addListener(
                        (o, a, b) -> {
                            if (b == null) dispose();
                        });
        library();
        if (background) reload(null);
    }

    private void dispose() {
        generation++;
        loadSequence++;
        if (gamePoll != null) gamePoll.stop();
        if (contents != null) contents.dispose();
    }

    @FunctionalInterface
    interface Job<T> {
        T run(InstanceFiles.Progress progress) throws Exception;
    }

    private <T> void run(Job<T> work, Consumer<T> success) {
        if (busy) return;
        busy = true;
        cancelled = false;
        cancel.setDisable(false);
        body.setDisable(true);
        scroll.setVvalue(0);
        var task =
                new Task<T>() {
                    protected T call() throws Exception {
                        updateMessage("Préparation…");
                        return work.run(
                                (step, done, total) -> {
                                    if (step.startsWith("Publication")
                                            || step.startsWith("Lancement")
                                            || step.startsWith("Installation et vérification"))
                                        Platform.runLater(() -> cancel.setDisable(true));
                                    if (cancelled)
                                        throw new InterruptedIOException(
                                                "Opération annulée au dernier point sûr.");
                                    updateMessage(step);
                                    updateProgress(total > 0 ? done : -1, total > 0 ? total : 1);
                                });
                    }
                };
        status.textProperty().bind(task.messageProperty());
        progress.progressProperty().bind(task.progressProperty());
        visible(progress, true);
        visible(cancel, launching);
        Runnable finish =
                () -> {
                    busy = false;
                    status.textProperty().unbind();
                    status.setText(notice);
                    progress.progressProperty().unbind();
                    visible(progress, false);
                    visible(cancel, false);
                    body.setDisable(false);
                };
        task.setOnFailed(
                e -> {
                    finish.run();
                    status.setText("Opération impossible · " + task.getException().getMessage());
                    if (launching && primary != null) primary.setText("Réessayer");
                    launching = false;
                });
        task.setOnSucceeded(
                e -> {
                    finish.run();
                    launching = false;
                    if (!background || scroll.getScene() != null) success.accept(task.getValue());
                });
        new Thread(task, "instance-operation").start();
    }

    private record Library(
            List<LocalInstance> installed, List<OfficialInstance> published, String notice) {}

    void reload(String selected) {
        run(
                p -> {
                    var installed = manager.list();
                    if (personal) return new Library(installed, List.of(), "");
                    try {
                        var result = new OfficialInstanceService().loadCatalog();
                        return new Library(
                                installed,
                                result.instances(),
                                result.offline() || result.message().contains("cache")
                                        ? result.message()
                                        : "");
                    } catch (IOException ex) {
                        return new Library(
                                installed,
                                List.of(),
                                "Catalogue inaccessible · " + ex.getMessage());
                    }
                },
                result -> {
                    notice = result.notice();
                    status.setText(notice);
                    display(result.installed(), result.published());
                    if (selected != null
                            && (locals.containsKey(selected) || catalog.containsKey(selected)))
                        details(selected);
                    else if (personal || current != null) library();
                });
    }

    void display(List<LocalInstance> installed, List<OfficialInstance> published) {
        locals.clear();
        catalog.clear();
        for (var local : installed)
            if (InstancePolicy.of(local).personal() == personal) locals.put(local.id(), local);
        if (!personal)
            published.stream()
                    .sorted(Comparator.comparingInt(OfficialInstance::getId).reversed())
                    .forEach(i -> catalog.put(key(i), i));
        catalogLoaded = true;
        if (personal) render();
        else if (current == null) showStudio();
    }

    @FXML private VBox studio, inlineContentsHost;
    @FXML private StackPane bannerPane;
    @FXML private ComboBox<OfficialInstance> instanceSelector;
    @FXML private Label instanceNameLabel, instanceVersionLabel;
    @FXML private Button instancePlayButton, previousInstanceButton, nextInstanceButton;
    @FXML private Button studioMods, studioResources, studioShaders;
    @FXML private MenuButton studioMenu;
    private String studioId;
    private boolean selecting;
    private boolean catalogLoaded;

    private void initializeStudio() {
        ViewSupport.hero(bannerPane);
        for (var b : List.of(instancePlayButton, previousInstanceButton, nextInstanceButton))
            ViewSupport.cardHover(b);
        instanceSelector.setConverter(
                new javafx.util.StringConverter<>() {
                    public String toString(OfficialInstance item) {
                        return item == null ? "Choisir une instance officielle" : item.getName();
                    }

                    public OfficialInstance fromString(String value) {
                        return null;
                    }
                });
        instanceSelector
                .valueProperty()
                .addListener(
                        (o, old, item) -> {
                            if (!selecting && item != null) selectOfficial(item);
                        });
        previousInstanceButton.setOnAction(
                e -> instanceSelector.getSelectionModel().selectPrevious());
        nextInstanceButton.setOnAction(e -> instanceSelector.getSelectionModel().selectNext());
        instancePlayButton.setOnAction(e -> launch(studioId));
        studioMods.setOnAction(e -> showStudioContent(Kind.MODS, studioMods));
        studioResources.setOnAction(e -> showStudioContent(Kind.RESOURCE_PACKS, studioResources));
        studioShaders.setOnAction(e -> showStudioContent(Kind.SHADERS, studioShaders));
    }

    private void showStudioContent(Kind kind, Button active) {
        for (var button : List.of(studioMods, studioResources, studioShaders))
            button.pseudoClassStateChanged(
                    javafx.css.PseudoClass.getPseudoClass("selected"), button == active);
        contents.show(studioId, kind);
    }

    private void showStudio() {
        body.getChildren().setAll(studio);
        var selected = catalog.get(studioId);
        if (selected == null && !catalog.isEmpty()) selected = catalog.values().iterator().next();
        selecting = true;
        instanceSelector.getSelectionModel().clearSelection();
        instanceSelector.getItems().setAll(catalog.values());
        if (selected != null) instanceSelector.getSelectionModel().select(selected);
        else instanceSelector.setValue(null);
        selecting = false;
        selectOfficial(selected);
    }

    private void updateStudioMenu(boolean installed) {
        studioMenu.getItems().clear();
        if (installed) {
            item(studioMenu, "Désinstaller l’instance", () -> uninstall(studioId));
        }
        var localMenu = new Menu("Installations locales");
        for (var local : locals.values())
            if (!catalog.containsKey(local.id())) {
                var entry = new MenuItem(local.name());
                entry.setOnAction(e -> details(local.id()));
                localMenu.getItems().add(entry);
            }
        if (!localMenu.getItems().isEmpty()) studioMenu.getItems().add(localMenu);
        item(studioMenu, "Restaurer une instance…", this::recovery);
    }

    private void selectOfficial(OfficialInstance item) {
        dispose();
        studioId = item == null ? null : key(item);
        primary = instancePlayButton;
        int index = instanceSelector.getItems().indexOf(item);
        previousInstanceButton.setDisable(index <= 0);
        nextInstanceButton.setDisable(index < 0 || index >= catalog.size() - 1);
        instanceSelector.setDisable(item == null);
        boolean installed = locals.containsKey(studioId);
        updateStudioMenu(installed);
        for (var button : List.of(studioMods, studioResources, studioShaders)) {
            button.setDisable(!installed);
            button.pseudoClassStateChanged(
                    javafx.css.PseudoClass.getPseudoClass("selected"), false);
        }
        artwork.accept(item == null ? null : item.getImagePath());
        instancePlayButton.setDisable(!installed && (item == null || !item.isDownloadAvailable()));
        instancePlayButton.setText(
                installed ? "Jouer" : item == null && catalogLoaded ? "Indisponible" : "Installer");
        if (item == null) {
            instanceNameLabel.setText(catalogLoaded ? "Aucune instance officielle" : "Chargement…");
            instanceVersionLabel.setText(
                    catalogLoaded ? "Aucune instance disponible pour le moment." : "");
            inlineContentsHost.getChildren().clear();
            return;
        }
        instanceNameLabel.setText(item.getName());
        String version = item.getLoaderVersion();
        instanceVersionLabel.setText(
                "Minecraft "
                        + item.getMinecraftVersion()
                        + " • "
                        + item.getModLoader()
                        + (version == null || version.isBlank() ? "" : " " + version));
        if (!installed) {
            inlineContentsHost
                    .getChildren()
                    .setAll(
                            label(
                                    item.isDownloadAvailable()
                                            ? "Installe cette instance pour consulter ses contenus."
                                            : "Archive indisponible.",
                                    "muted"));
            return;
        }
        contents = new InstanceContentsPane(manager);
        inlineContentsHost.getChildren().setAll(contents);
        showStudioContent(Kind.MODS, studioMods);
        String id = studioId;
        var local = locals.get(id);
        long sequence = loadSequence;
        Thread.startVirtualThread(
                () -> {
                    var state = manager.status(local, item).state();
                    boolean running = background && InstanceLaunch.running(id);
                    Platform.runLater(
                            () -> {
                                if (sequence != loadSequence || launching) return;
                                instancePlayButton.setDisable(running);
                                instancePlayButton.setText(
                                        running
                                                ? "En jeu"
                                                : switch (state) {
                                                    case INSTALLED -> "Jouer";
                                                    case UPDATE_AVAILABLE ->
                                                            "Mettre à jour et jouer";
                                                    default -> "Réessayer";
                                                });
                            });
                });
    }

    private void library() {
        dispose();
        current = null;
        primary = null;
        artwork.accept(null);
        scroll.setVvalue(0);
        if (!personal) {
            showStudio();
            return;
        }
        var create = button("＋  Créer une instance", this::create);
        create.getStyleClass().add("instance-play-button");
        var menu = new MenuButton("•••");
        menu.setAccessibleText("Restaurer une instance");
        item(menu, "Restaurer une instance…", this::recovery);
        var toolbar =
                line(
                        create,
                        button("Importer une instance", this::importPack),
                        menu);
        body.getChildren()
                .setAll(
                        label("BIBLIOTHÈQUE PERSONNELLE", "eyebrow"),
                        label("Mes instances", "page-title"),
                        toolbar,
                        line(search, filter, sort),
                        grid,
                        empty);
        render();
    }

    private String name(String id) {
        return catalog.containsKey(id) ? catalog.get(id).getName() : locals.get(id).name();
    }

    private String mc(String id) {
        return catalog.containsKey(id)
                ? catalog.get(id).getMinecraftVersion()
                : locals.get(id).minecraft();
    }

    private ModLoader loader(String id) {
        return catalog.containsKey(id) ? catalog.get(id).getModLoader() : locals.get(id).loader();
    }

    private String image(String id) {
        return catalog.containsKey(id) ? catalog.get(id).getImagePath() : locals.get(id).image();
    }

    private static String versionKey(String version) {
        return java.util.regex.Pattern.compile("[0-9]+")
                .matcher(version)
                .replaceAll(
                        match ->
                                "0".repeat(Math.max(0, 8 - match.group().length()))
                                        + match.group());
    }

    private void render() {
        var ids = new ArrayList<>(locals.keySet());
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        ids.removeIf(
                id ->
                        !(name(id) + " " + mc(id) + " " + loader(id))
                                        .toLowerCase(Locale.ROOT)
                                        .contains(query)
                                || filter.getSelectionModel().getSelectedIndex() > 0
                                        && !loader(id).name().equals(filter.getValue()));
        Comparator<String> byName = Comparator.comparing(this::name, String.CASE_INSENSITIVE_ORDER);
        switch (sort.getSelectionModel().getSelectedIndex()) {
            case 1 -> ids.sort(byName);
            case 2 -> ids.sort(byName.reversed());
            case 3 -> ids.sort(Comparator.comparing((String id) -> versionKey(mc(id))).reversed());
        }
        grid.getChildren().clear();
        for (var id : ids) {
            var art = picture(image(id), 148);
            if (image(id) == null || image(id).isBlank())
                art.getStyleClass().add("profile-default");
            var title = label(name(id), "card-title");
            var info = label("Minecraft " + mc(id) + "   ·   " + loader(id), "muted");
            var action = button(locals.containsKey(id) ? "Jouer" : "Installer", () -> launch(id));
            action.getStyleClass().add("instance-play-button");
            action.setDisable(!locals.containsKey(id) && !catalog.get(id).isDownloadAvailable());
            var more = button("Détails", () -> details(id));
            var card = new VBox(12, art, title, info, line(action, more));
            card.setAlignment(Pos.TOP_LEFT);
            card.getStyleClass().addAll("surface-card", "instance-tile");
            card.setMinWidth(0);
            card.setPrefWidth(300);
            art.setOnMouseClicked(e -> details(id));
            art.setCursor(javafx.scene.Cursor.HAND);
            ViewSupport.cardHover(more);
            grid.getChildren().add(card);
            if (grid.getChildren().size() <= 12) ViewSupport.reveal(card);
        }
        empty.setMaxWidth(Double.MAX_VALUE);
        empty.setText(
                (!query.isBlank() || filter.getSelectionModel().getSelectedIndex() > 0)
                        ? "Aucune instance ne correspond à ces critères."
                        : personal
                                ? "Ta bibliothèque est prête. Crée un monde Vanilla, choisis un"
                                        + " modloader ou importe un export Prism."
                                : "Aucun modpack publié pour le moment.");
        visible(empty, ids.isEmpty());
        visible(grid, !ids.isEmpty());
    }

    private Region picture(String source, int height) {
        var art = new Region();
        art.setMinHeight(height);
        art.setPrefHeight(height);
        art.setMaxHeight(height);
        art.setMinWidth(0);
        art.getStyleClass().add("profile-picture");
        ViewSupport.rounded(art, 14);
        var size = new BackgroundSize(1, 1, true, true, false, true);
        if (source != null && !source.isBlank())
            ArtworkService.load(source)
                    .thenAccept(
                            img -> {
                                if (img != null)
                                    Platform.runLater(
                                            () -> {
                                                art.getStyleClass().remove("profile-picture");
                                                art.setBackground(
                                                        new Background(
                                                                new BackgroundImage(
                                                                        img,
                                                                        BackgroundRepeat.NO_REPEAT,
                                                                        BackgroundRepeat.NO_REPEAT,
                                                                        BackgroundPosition.CENTER,
                                                                        size)));
                                                ViewSupport.reveal(art);
                                            });
                            });
        return art;
    }

    private void launch(String id) {
        if (busy) return;
        launching = true;
        var target = catalog.get(id);
        boolean install = !locals.containsKey(id);
        run(
                p -> InstanceLaunch.start(id, target, install, p),
                result -> {
                    switch (result) {
                        case CONNECT -> {
                            if (account != null)
                                account.accept(
                                        () -> {
                                            details(id);
                                            launch(id);
                                        });
                            else status.setText("Connecte ton compte Minecraft.");
                        }
                        case INSTALLED -> reload(id);
                        case STARTED -> {
                            status.setText("Lancement demandé à Prism.");
                            if (scroll.getScene() != null) {
                                details(id);
                                status.setText("Lancement demandé à Prism.");
                            } else onLaunched.run();
                        }
                    }
                });
    }

    void details(String id) {
        dispose();
        current = id;
        artwork.accept(image(id));
        scroll.setVvalue(0);
        var local = locals.get(id);
        var target = catalog.get(id);
        var published = target != null ? target : local.official();
        String version = published == null ? local.loaderVersion() : published.getLoaderVersion();
        String meta =
                "Minecraft "
                        + mc(id)
                        + "    ·    "
                        + loader(id)
                        + (version == null ? "" : " " + version)
                        + (published == null
                                ? ""
                                : "    ·    Pack " + published.getModpackVersion());
        var icon = picture(image(id), 78);
        if (image(id) == null || image(id).isBlank()) icon.getStyleClass().add("profile-default");
        icon.setMinWidth(78);
        icon.setMaxWidth(78);
        var title = label(name(id), "page-title");
        var identity = new VBox(6, title, label(meta, "muted"));
        identity.setMinWidth(0);
        HBox.setHgrow(identity, Priority.ALWAYS);
        var heading = new HBox(18, icon, identity);
        heading.setAlignment(Pos.CENTER_LEFT);
        var stats = label("", "muted");
        ViewSupport.collapseWhenEmpty(stats);
        var description =
                label(
                        published == null
                                ? "Instance personnelle"
                                : published.description().isBlank()
                                        ? (target == null
                                                ? "Installation locale hors catalogue"
                                                : "Modpack officiel de Cookies Studio")
                                        : published.description(),
                        "page-description");
        primary = button(local == null ? "Installer" : "Jouer", () -> launch(id));
        primary.getStyleClass().add("instance-play-button");
        primary.setDisable(local == null && !target.isDownloadAvailable());
        var actions = line(primary);
        var hero = new VBox(12, heading, description, stats, actions);
        hero.getStyleClass().addAll("surface-card", "instance-hero");
        var banner = picture(image(id), 220);
        banner.setMaxHeight(Double.MAX_VALUE);
        banner.setMinHeight(0);
        var header = new StackPane(banner, hero);
        header.setMinWidth(0);
        ViewSupport.rounded(header, 18);
        body.getChildren()
                .setAll(
                        button(personal ? "‹  Mes instances" : "‹  Cookies Studio", this::library),
                        header);
        if (local == null) {
            if (!target.isDownloadAvailable()) stats.setText("Archive indisponible");
            return;
        }
        var menu = new MenuButton("•••");
        menu.setAccessibleText("Actions de l’instance");
        actions.getChildren().add(menu);
        if (InstancePolicy.of(local).personal()) {
            item(
                    menu,
                    "Renommer",
                    () ->
                            input("Nom de l’instance", local.name())
                                    .ifPresent(n -> edit(p -> manager.rename(id, n))));
            item(menu, "Changer l’image", this::illustration);
            if (local.image() != null && !local.image().isBlank())
                item(menu, "Retirer l’image", () -> edit(p -> manager.illustration(id, null)));
            item(
                    menu,
                    "Dupliquer",
                    () ->
                            input("Nom de la copie", local.name() + " – copie")
                                    .ifPresent(
                                            n ->
                                                    run(
                                                            p -> manager.duplicate(id, n, p),
                                                            copy -> reload(copy.id()))));
            item(menu, "Exporter pour Prism", () -> export(id));
            item(
                    menu,
                    "Ouvrir le dossier",
                    () ->
                            run(
                                    p -> {
                                        openFolder(manager.folder(id));
                                        return null;
                                    },
                                    ignored -> {}));
            item(
                    menu,
                    "Mémoire vive",
                    () ->
                            input(
                                            "RAM en Mio (1024 à "
                                                    + MemorySettings.maxMiB()
                                                    + ", 0 pour rétablir les réglages globaux)",
                                            "0")
                                    .ifPresent(
                                            value ->
                                                    edit(
                                                            p ->
                                                                    manager.memory(
                                                                            id,
                                                                            Integer.parseInt(
                                                                                    value
                                                                                            .strip())))));
            item(menu, "Changer de modloader", () -> changeLoader(local));
            item(
                    menu,
                    "Paramètres Prism",
                    () ->
                            run(
                                    p -> {
                                        manager.configure(id);
                                        return null;
                                    },
                                    ignored -> {}));
        }
        item(menu, "Déplacer", this::move);
        item(menu, "Rétablir le lien Prism", () -> edit(p -> manager.repairLink(id)));
        item(menu, "Restaurer une instance…", this::recovery);
        item(menu, "Désinstaller l’instance", () -> uninstall(id));
        var tabs = line();
        tabs.getStyleClass().add("content-tabs");
        var host = new VBox(8);
        host.setMinWidth(0);
        var panel = new VBox(14, tabs, host);
        panel.setMinWidth(0);
        panel.getStyleClass().addAll("surface-card", "instance-customization", "instance-details");
        body.getChildren().add(panel);
        contents = new InstanceContentsPane(manager);
        var buttons = new LinkedHashMap<Object, Button>();
        for (Object tab :
                List.of(
                        Kind.MODS,
                        Section.WORLDS,
                        Section.SERVERS,
                        Kind.RESOURCE_PACKS,
                        Kind.SHADERS,
                        Section.SHOTS,
                        Section.LOGS)) {
            String titleText =
                    tab instanceof Section section
                            ? section.title
                            : switch ((Kind) tab) {
                                case MODS -> "Mods";
                                case RESOURCE_PACKS -> "Packs de ressources";
                                case SHADERS -> "Shaders";
                            };
            var tabButton = new Button(titleText);
            buttons.put(tab, tabButton);
            tabButton.setOnAction(
                    e -> {
                        for (var b : buttons.values())
                            b.pseudoClassStateChanged(
                                    javafx.css.PseudoClass.getPseudoClass("selected"),
                                    b == tabButton);
                        int request = ++generation;
                        contents.dispose();
                        if (tab instanceof Kind kind) {
                            host.getChildren().setAll(contents);
                            contents.countChanged =
                                    count -> tabButton.setText(titleText + "  " + count);
                            contents.show(id, kind);
                        } else files(id, (Section) tab, host, tabButton, request);
                        ViewSupport.reveal(host);
                    });
            tabs.getChildren().add(tabButton);
        }
        buttons.get(Kind.MODS).fire();
        var action = primary;
        long sequence = loadSequence;
        Thread.startVirtualThread(
                () -> {
                    try {
                        Path verified = manager.folder(id);
                        var service = new InstanceContentService(manager);
                        for (var entry : buttons.entrySet()) {
                            Object type = entry.getKey();
                            String caption;
                            int count;
                            if (type instanceof Section section) {
                                caption = section.title;
                                count = InstanceFilesView.entries(verified, section).size();
                            } else {
                                var kind = (Kind) type;
                                caption =
                                        switch (kind) {
                                            case MODS -> "Mods";
                                            case RESOURCE_PACKS -> "Packs de ressources";
                                            case SHADERS -> "Shaders";
                                        };
                                count = service.count(id, kind);
                            }
                            Platform.runLater(
                                    () -> {
                                        if (sequence == loadSequence
                                                && entry.getValue().getText().equals(caption))
                                            entry.getValue().setText(caption + "  " + count);
                                    });
                        }
                    } catch (IOException failure) {
                        Platform.runLater(
                                () -> {
                                    if (sequence == loadSequence && !busy)
                                        status.setText(
                                                "Comptage incomplet · " + failure.getMessage());
                                });
                    }
                });
        gamePoll =
                new javafx.animation.Timeline(
                        new javafx.animation.KeyFrame(
                                javafx.util.Duration.seconds(5),
                                event -> {
                                    if (polling
                                            || busy
                                            || action != primary
                                            || page.getScene() == null) return;
                                    polling = true;
                                    Thread.startVirtualThread(
                                            () -> {
                                                boolean inGame = InstanceLaunch.running(id);
                                                Platform.runLater(
                                                        () -> {
                                                            polling = false;
                                                            if (sequence != loadSequence
                                                                    || action != primary) return;
                                                            if (inGame) {
                                                                action.setText("En jeu");
                                                                action.setDisable(true);
                                                            } else if (action.getText()
                                                                    .equals("En jeu")) details(id);
                                                        });
                                            });
                                }));
        gamePoll.setCycleCount(javafx.animation.Animation.INDEFINITE);
        if (background && page.getScene() != null) gamePoll.play();
        Thread.startVirtualThread(
                () -> {
                    var state = manager.status(local, target);
                    boolean running = InstanceLaunch.running(id);
                    try {
                        String session = InstanceFilesView.stats(manager.folder(id));
                        Platform.runLater(() -> stats.setText(session));
                    } catch (IOException ex) {
                        Platform.runLater(() -> stats.setText(ex.getMessage()));
                    }
                    Platform.runLater(
                            () -> {
                                if (sequence != loadSequence || action != primary) return;
                                action.setDisable(running);
                                action.setText(
                                        running
                                                ? "En jeu"
                                                : switch (state.state()) {
                                                    case INSTALLED -> "Jouer";
                                                    case UPDATE_AVAILABLE ->
                                                            "Mettre à jour et jouer";
                                                    default -> "Réessayer";
                                                });
                                if (state.state() != InstanceManager.State.INSTALLED)
                                    stats.setText(state.message() + "   " + stats.getText());
                            });
                });
    }

    private void files(String id, Section section, VBox host, Button tab, int request) {
        host.getChildren().setAll(label("Lecture…", "muted"));
        Thread.startVirtualThread(
                () -> {
                    try {
                        var items = InstanceFilesView.entries(manager.folder(id), section);
                        Platform.runLater(
                                () -> {
                                    if (generation != request) return;
                                    tab.setText(section.title + "  " + items.size());
                                    var list = new ListView<InstanceFilesView.Entry>();
                                    list.getItems().setAll(items);
                                    list.setPlaceholder(
                                            label("Aucun élément dans cette instance.", "muted"));
                                    list.setPrefHeight(
                                            Math.max(100, Math.min(260, items.size() * 46)));
                                    var preview = new VBox(8);
                                    host.getChildren().setAll(list, preview);
                                    list.getSelectionModel()
                                            .selectedItemProperty()
                                            .addListener(
                                                    (o, old, entry) -> {
                                                        preview.getChildren().clear();
                                                        if (entry == null || entry.path() == null)
                                                            return;
                                                        if (section == Section.WORLDS)
                                                            preview.getChildren()
                                                                    .add(
                                                                            button(
                                                                                    "Ouvrir ce"
                                                                                        + " monde"
                                                                                        + " dans"
                                                                                        + " l’explorateur",
                                                                                    () ->
                                                                                            run(
                                                                                                    p -> {
                                                                                                        openFolder(
                                                                                                                entry
                                                                                                                        .path());
                                                                                                        return null;
                                                                                                    },
                                                                                                    ignored -> {})));
                                                        if (section == Section.SHOTS) {
                                                            var image =
                                                                    new javafx.scene.image
                                                                            .ImageView(
                                                                            new javafx.scene.image
                                                                                    .Image(
                                                                                    entry.path()
                                                                                            .toUri()
                                                                                            .toString(),
                                                                                    1400,
                                                                                    600,
                                                                                    true,
                                                                                    true,
                                                                                    true));
                                                            image.fitWidthProperty()
                                                                    .bind(host.widthProperty());
                                                            image.setPreserveRatio(true);
                                                            image.setFitHeight(460);
                                                            preview.getChildren().add(image);
                                                        }
                                                        if (section == Section.LOGS) {
                                                            var text = new TextArea();
                                                            text.setEditable(false);
                                                            text.setWrapText(true);
                                                            preview.getChildren().add(text);
                                                            Thread.startVirtualThread(
                                                                    () -> {
                                                                        try {
                                                                            String log =
                                                                                    InstanceFilesView
                                                                                            .log(
                                                                                                    entry
                                                                                                            .path());
                                                                            Platform.runLater(
                                                                                    () ->
                                                                                            text
                                                                                                    .setText(
                                                                                                            log));
                                                                        } catch (IOException ex) {
                                                                            Platform.runLater(
                                                                                    () ->
                                                                                            text
                                                                                                    .setText(
                                                                                                            ex
                                                                                                                    .getMessage()));
                                                                        }
                                                                    });
                                                        }
                                                    });
                                    list.getSelectionModel().selectFirst();
                                });
                    } catch (Exception ex) {
                        Platform.runLater(
                                () -> {
                                    if (generation == request)
                                        host.getChildren().setAll(label(ex.getMessage(), "muted"));
                                });
                    }
                });
    }

    @FunctionalInterface
    interface Change {
        void apply(InstanceFiles.Progress progress) throws Exception;
    }

    private void edit(Change change) {
        String id = current;
        run(
                p -> {
                    change.apply(p);
                    return id;
                },
                this::reload);
    }

    private void changeLoader(LocalInstance local) {
        var dialog = new ChoiceDialog<>(local.loader(), ModLoader.values());
        dialog.initOwner(owner());
        dialog.setHeaderText("Modloader pour Minecraft " + local.minecraft());
        ThemeService.attach(dialog);
        dialog.showAndWait()
                .ifPresent(
                        loader ->
                                run(
                                        p -> new PrismVersions().loaders(local.minecraft(), loader),
                                        versions -> {
                                            if (versions.isEmpty()) {
                                                status.setText(
                                                        "Aucune version compatible publiée.");
                                                return;
                                            }
                                            var version =
                                                    new ChoiceDialog<>(
                                                            versions.getFirst(), versions);
                                            version.initOwner(owner());
                                            version.setHeaderText("Version de " + loader);
                                            ThemeService.attach(version);
                                            var choice =
                                                    loader == ModLoader.VANILLA
                                                            ? Optional.of("")
                                                            : version.showAndWait();
                                            choice.ifPresent(
                                                    value -> {
                                                        if (confirm(
                                                                "Changer le modloader ?",
                                                                "Une sauvegarde sera conservée."
                                                                    + " Vérifie la compatibilité"
                                                                    + " des mods avant de jouer."))
                                                            edit(
                                                                    p ->
                                                                            manager.changeLoader(
                                                                                    local.id(),
                                                                                    loader,
                                                                                    value,
                                                                                    p));
                                                    });
                                        }));
    }

    private void export(String id) {
        var chooser = new FileChooser();
        chooser.setInitialFileName("instance.zip");
        if (!confirm(
                "Exporter cette instance ?",
                "L’archive peut contenir des mondes, des captures et des configurations privées."
                        + " Vérifie son contenu avant de la partager.")) return;
        var file = chooser.showSaveDialog(owner());
        if (file != null)
            run(
                    p -> {
                        manager.export(id, file.toPath(), p);
                        return file;
                    },
                    f -> status.setText("Export terminé · " + f));
    }

    private void create() {
        run(
                p -> new PrismVersions().minecraft(),
                versions -> {
                    var dialog =
                            new InstanceCreationDialog(
                                    owner(), versions, new PrismVersions()::loaders);
                    dialog.showAndWait()
                            .ifPresent(
                                    choice ->
                                            run(
                                                    p -> {
                                                        var local =
                                                                manager.create(
                                                                        choice.name(),
                                                                        choice.minecraft(),
                                                                        choice.loader(),
                                                                        choice.version(),
                                                                        p);
                                                        if (choice.image() != null)
                                                            try {
                                                                manager.illustration(
                                                                        local.id(), choice.image());
                                                            } catch (IOException ex) {
                                                                Platform.runLater(
                                                                        () -> {
                                                                            var alert =
                                                                                    new Alert(
                                                                                            Alert
                                                                                                    .AlertType
                                                                                                    .WARNING,
                                                                                            "Instance"
                                                                                                + " créée"
                                                                                                + " sans"
                                                                                                + " illustration"
                                                                                                + " · "
                                                                                                    + ex
                                                                                                            .getMessage());
                                                                            ThemeService.attach(
                                                                                    alert);
                                                                            alert.show();
                                                                        });
                                                            }
                                                        return local;
                                                    },
                                                    i -> reload(i.id())));
                });
    }

    private String id() {
        return current;
    }

    private boolean inScope(LocalInstance i) {
        return InstancePolicy.of(i).personal() == personal
                && (current == null || i.id().equals(current));
    }

    private boolean confirm(String header, String message) {
        var dialog =
                new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.OK, ButtonType.CANCEL);
        dialog.initOwner(owner());
        dialog.setHeaderText(header);
        ThemeService.attach(dialog);
        return dialog.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private Optional<String> input(String title, String value) {
        var dialog = new TextInputDialog(value);
        dialog.initOwner(owner());
        dialog.setHeaderText(title);
        ThemeService.attach(dialog);
        return dialog.showAndWait();
    }

    private void illustration() {
        String id = id();
        if (id == null) return;
        var chooser = new FileChooser();
        chooser.getExtensionFilters()
                .add(new FileChooser.ExtensionFilter("Images", "*.png", "*.jpg", "*.jpeg"));
        var file = chooser.showOpenDialog(owner());
        if (file != null)
            run(
                    p -> {
                        manager.illustration(id, file.toPath());
                        return null;
                    },
                    v -> reload(id));
    }

    private void importPack() {
        var chooser = new FileChooser();
        chooser.getExtensionFilters()
                .add(new FileChooser.ExtensionFilter("Export Prism / MultiMC", "*.zip"));
        var archive = chooser.showOpenDialog(owner());
        if (archive == null) return;
        input("Nom de l'instance importée", archive.getName().replaceFirst("\\.zip$", ""))
                .ifPresent(
                        name ->
                                run(
                                        p -> manager.importArchive(name, archive.toPath(), p),
                                        i -> reload(i.id())));
    }

    private void move() {
        String id = id();
        if (id == null) return;
        var chooser = new DirectoryChooser();
        chooser.setTitle("Dossier de destination de l'instance");
        var destination = chooser.showDialog(owner());
        if (destination == null) return;
        if (confirm(
                "Déplacer " + locals.get(current).name(),
                "Actuel : "
                        + locals.get(current).location()
                        + "\nDestination : "
                        + destination
                        + "\n"
                        + "La copie sera vérifiée. L'ancien dossier sera conservé comme sauvegarde"
                        + " après la bascule."))
            run(
                    p -> {
                        manager.move(id, destination.toPath(), p);
                        return null;
                    },
                    v -> reload(id));
    }

    private void uninstall(String id) {
        if (id == null) return;
        run(
                p -> {
                    Path folder = manager.folder(id);
                    boolean worlds =
                            Files.isDirectory(folder.resolve(".minecraft/saves"))
                                    || Files.isDirectory(folder.resolve("minecraft/saves"));
                    return worlds;
                },
                worlds -> {
                    var backup = new CheckBox("Conserver une sauvegarde complète");
                    backup.setSelected(true);
                    var text =
                            new Label(
                                    locals.get(id).name()
                                            + "\n"
                                            + locals.get(id).location()
                                            + "\n"
                                            + (worlds
                                                    ? "Un dossier de mondes est présent."
                                                    : "Aucun dossier de mondes détecté.")
                                            + "\n"
                                            + "Cette action retire tous les mods, réglages, mondes"
                                            + " et captures de cette instance. Sans sauvegarde, ces"
                                            + " données seront supprimées.");
                    text.setWrapText(true);
                    var dialog = new Alert(Alert.AlertType.CONFIRMATION);
                    dialog.initOwner(owner());
                    dialog.setHeaderText("Désinstaller cette instance ?");
                    dialog.getDialogPane().setContent(new VBox(14, text, backup));
                    ThemeService.attach(dialog);
                    if (dialog.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK) {
                        boolean keep = backup.isSelected();
                        run(
                                p -> {
                                    manager.uninstall(id, keep, p);
                                    return null;
                                },
                                v -> reload(null));
                    }
                });
    }

    private void recovery() {
        run(
                p ->
                        manager.operations().stream()
                                .filter(
                                        j ->
                                                inScope(j.before())
                                                        && !Set.of("ABANDONED", "RESTORED")
                                                                .contains(j.phase())
                                                        && (!j.phase().equals("COMPLETE")
                                                                || !j.backup().isEmpty()))
                                .toList(),
                operations -> {
                    if (operations.isEmpty()) {
                        status.setText("Aucune sauvegarde à restaurer ni installation interrompue.");
                        return;
                    }
                    var choices =
                            new ChoiceDialog<InstanceManager.Journal>(
                                    operations.getLast(), operations);
                    choices.initOwner(owner());
                    choices.setHeaderText("Choisis une sauvegarde ou une installation interrompue");
                    ThemeService.attach(choices);
                    choices.showAndWait()
                            .ifPresent(
                                    j -> {
                                        if (confirm(
                                                "Récupération",
                                                j.kind()
                                                        + " — "
                                                        + j.before().name()
                                                        + "\nÉtat : "
                                                        + j.phase()
                                                        + "\n"
                                                        + j.note()
                                                        + "\n"
                                                        + (j.phase().equals("PREPARED")
                                                                ? "Annuler la préparation et"
                                                                      + " conserver l'installation"
                                                                      + " actuelle ?"
                                                                : "Restaurer la sauvegarde ? La"
                                                                      + " version remplacée sera"
                                                                      + " conservée séparément.")))
                                            run(
                                                    p -> {
                                                        if (j.phase().equals("PREPARED"))
                                                            manager.abandon(j.operation());
                                                        else manager.restore(j.operation());
                                                        return null;
                                                    },
                                                    v -> reload(j.before().id()));
                                    });
                });
    }

    private static void openFolder(Path path) throws IOException {
        if (!java.awt.Desktop.isDesktopSupported())
            throw new IOException("Ouverture du dossier indisponible");
        java.awt.Desktop.getDesktop().open(path.toFile());
    }
}
