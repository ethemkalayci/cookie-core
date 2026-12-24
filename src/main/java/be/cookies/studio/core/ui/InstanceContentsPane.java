package be.cookies.studio.core.ui;

import be.cookies.studio.core.service.*;

import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;

import java.io.*;
import java.nio.file.*;
import java.util.List;

/** Embedded content browser; all archive and file operations run outside the FX thread. */
public final class InstanceContentsPane extends VBox {
    private final InstanceContentService service;
    private final Label status =
            new Label("Choisis Mods, Resource Packs ou Shaders pour afficher les contenus ici.");
    private final ListView<InstanceContentService.Item> list = new ListView<>();
    private final Button add = new Button("Ajouter"), folder = new Button("Ouvrir le dossier");
    private final ProgressBar progress = new ProgressBar();
    private final TextField search = new TextField();
    private final ComboBox<String> filter = new ComboBox<>();
    private final Label counter = new Label();
    private final javafx.collections.ObservableList<InstanceContentService.Item> all =
            javafx.collections.FXCollections.observableArrayList();
    private final javafx.collections.transformation.FilteredList<InstanceContentService.Item>
            filtered = new javafx.collections.transformation.FilteredList<>(all);
    private String instanceId;
    private InstanceContentService.Kind kind;
    private int generation;
    private boolean mutating;

    public InstanceContentsPane(InstanceManager manager) {
        this.manager = manager;
        service = new InstanceContentService(manager);
        sceneProperty()
                .addListener(
                        (o, a, b) -> {
                            if (b == null) dispose();
                        });
        setSpacing(16);
        setMinWidth(0);
        status.setWrapText(true);
        status.setMinWidth(0);
        status.getStyleClass().add("muted");
        ViewSupport.collapseWhenEmpty(status);
        search.setId("contentSearch");
        search.setPromptText("Rechercher un contenu…");
        search.setAccessibleText("Rechercher dans les contenus");
        search.setMinWidth(0);
        HBox.setHgrow(search, Priority.ALWAYS);
        filter.getItems().setAll("Tous", "Actifs", "Désactivés");
        filter.setValue("Tous");
        filter.setAccessibleText("Filtrer les mods par état");
        search.textProperty().addListener((o, a, b) -> applyFilter());
        filter.setOnAction(e -> applyFilter());
        counter.getStyleClass().add("muted");
        list.setItems(filtered);
        list.getStyleClass().add("content-list");
        ViewSupport.rounded(list, 12);
        ViewSupport.rounded(progress, 8);
        list.setId("inlineContentList");
        list.setMinWidth(0);
        list.setPrefHeight(240);
        list.setPlaceholder(new Label("Aucun contenu installé dans cette catégorie."));
        list.setCellFactory(
                view ->
                        new ListCell<>() {
                            {
                                prefWidthProperty().bind(view.widthProperty().subtract(48));
                                setMaxWidth(Region.USE_PREF_SIZE);
                            }

                            @Override
                            protected void updateItem(
                                    InstanceContentService.Item item, boolean empty) {
                                super.updateItem(item, empty);
                                setText(null);
                                setGraphic(empty || item == null ? null : row(item));
                            }
                        });
        var actions = new FlowPane(8, 8, counter, folder, add, directory);
        actions.setAlignment(Pos.CENTER_LEFT);
        actions.getStyleClass().add("content-tools");
        counter.setTooltip(
                new Tooltip(
                        "La compatibilité des mods détectée reste partielle. Consulte les"
                            + " avertissements de chaque fichier."));
        progress.setMaxWidth(Double.MAX_VALUE);
        progress.setVisible(false);
        progress.setManaged(false);
        getChildren().addAll(new HBox(12, search, filter), actions, status, progress, list);
        controls(false);
        directory.setOnAction(
                e -> {
                    var file =
                            new javafx.stage.DirectoryChooser().showDialog(getScene().getWindow());
                    if (file != null) importFiles(List.of(file));
                });
        setOnDragOver(
                e -> {
                    if (editable && !mutating && e.getDragboard().hasFiles())
                        e.acceptTransferModes(javafx.scene.input.TransferMode.COPY);
                    e.consume();
                });
        setOnDragDropped(
                e -> {
                    boolean accept = editable && !mutating && e.getDragboard().hasFiles();
                    if (accept) importFiles(List.copyOf(e.getDragboard().getFiles()));
                    e.setDropCompleted(accept);
                    e.consume();
                });
        add.setOnAction(e -> addFiles());
        folder.setOnAction(
                e -> {
                    String id = instanceId;
                    var type = kind;
                    mutate(
                            p -> {
                                Path path = service.ensureFolder(id, type);
                                java.awt.Desktop.getDesktop().open(path.toFile());
                            });
                });
    }

    public void show(String id, InstanceContentService.Kind type) {
        kind = type;
        instanceId = id;
        search.clear();
        filter.setValue("Tous");
        load();
    }

    public InstanceContentService.Kind selectedKind() {
        return kind;
    }

    public void selectInstance(String id) {
        if (!java.util.Objects.equals(instanceId, id) || kind == null) {
            kind = InstanceContentService.Kind.MODS;
            search.clear();
            filter.setValue("Tous");
        }
        instanceId = id;
        load();
    }

    private void applyFilter() {
        String query = search.getText().strip().toLowerCase(java.util.Locale.ROOT);
        filtered.setPredicate(
                item ->
                        (query.isEmpty()
                                        || (item.name()
                                                        + " "
                                                        + item.file()
                                                        + " "
                                                        + item.version()
                                                        + " "
                                                        + item.author()
                                                        + " "
                                                        + item.description())
                                                .toLowerCase(java.util.Locale.ROOT)
                                                .contains(query))
                                && (kind != InstanceContentService.Kind.MODS
                                        || "Tous".equals(filter.getValue())
                                        || ("Désactivés".equals(filter.getValue())
                                                == item.disabled())));
        counter.setText(
                (filtered.size() == all.size()
                                ? String.valueOf(all.size())
                                : filtered.size() + " / " + all.size())
                        + (all.size() == 1 ? " élément" : " éléments"));
    }

    private void controls(boolean enabled) {
        directory.setDisable(!enabled || mutating);
        add.setDisable(!enabled || mutating);
        folder.setDisable(!enabled || mutating);
        list.setDisable(mutating);
    }

    private Task<?> loading;
    private Thread watcher;

    private void watch(String id, InstanceContentService.Kind type, int request) {
        if (getScene() == null) return;
        watcher =
                Thread.startVirtualThread(
                        () -> {
                            try (var serviceWatcher = FileSystems.getDefault().newWatchService()) {
                                var directory = service.directory(id, type);
                                if (!Files.isDirectory(directory)) return;
                                directory.register(
                                        serviceWatcher,
                                        StandardWatchEventKinds.ENTRY_CREATE,
                                        StandardWatchEventKinds.ENTRY_DELETE,
                                        StandardWatchEventKinds.ENTRY_MODIFY);
                                serviceWatcher.take();
                                Thread.sleep(320);
                                javafx.application.Platform.runLater(
                                        () -> {
                                            if (generation == request
                                                    && !mutating
                                                    && getScene() != null) load();
                                        });
                            } catch (InterruptedException ignored) {
                                Thread.currentThread().interrupt();
                            } catch (IOException ex) {
                                javafx.application.Platform.runLater(
                                        () -> {
                                            if (generation == request)
                                                status.setText(
                                                        "Surveillance indisponible · "
                                                                + ex.getMessage());
                                        });
                            }
                        });
    }

    private final InstanceManager manager;
    private boolean editable, canActivate;
    private final Button directory = new Button("Ajouter un dossier");
    public java.util.function.IntConsumer countChanged = n -> {};

    private static void visible(javafx.scene.Node n, boolean value) {
        n.setVisible(value);
        n.setManaged(value);
    }

    private java.util.Map<InstanceContentService.Item, Image> icons = java.util.Map.of();

    private record Data(
            List<InstanceContentService.Item> items,
            boolean writable,
            String engine,
            java.util.Map<InstanceContentService.Item, Image> icons) {}

    public void dispose() {
        generation++;
        if (watcher != null) watcher.interrupt();
        if (loading != null) loading.cancel();
        loading = null;
        icons = java.util.Map.of();
        all.clear();
    }

    private void load() {
        dispose();
        int request = generation;
        String id = instanceId;
        var type = kind;
        applyFilter();
        controls(false);
        editable = false;
        for (var control : List.of(add, folder, directory, filter)) visible(control, false);
        if (type == null || id == null) return;
        status.setText("Chargement…");
        list.setPlaceholder(new Label("Lecture des fichiers…"));
        Task<Data> task =
                new Task<>() {
                    protected Data call() throws Exception {
                        var items = service.list(id, type);
                        var decoded =
                                new java.util.IdentityHashMap<InstanceContentService.Item, Image>();
                        for (var entry : items) {
                            if (isCancelled()) throw new InterruptedIOException();
                            if (entry.image() != null)
                                try {
                                    var icon =
                                            new Image(
                                                    new ByteArrayInputStream(entry.image()),
                                                    48,
                                                    48,
                                                    true,
                                                    true);
                                    if (!icon.isError()) decoded.put(entry, icon);
                                } catch (RuntimeException invalid) {
                                    /* Icône générique si illisible. */
                                }
                        }
                        return new Data(
                                items,
                                InstancePolicy.of(manager.get(id)).writable(type),
                                type == InstanceContentService.Kind.SHADERS
                                        ? service.engine(id)
                                        : "",
                                decoded);
                    }
                };
        loading = task;
        task.setOnSucceeded(
                e -> {
                    if (request != generation) return;
                    var data = task.getValue();
                    icons = data.icons();
                    editable = data.writable();
                    canActivate =
                            type != InstanceContentService.Kind.SHADERS || !data.engine().isEmpty();
                    visible(folder, editable);
                    visible(add, editable);
                    visible(directory, type == InstanceContentService.Kind.RESOURCE_PACKS);
                    visible(filter, editable && type == InstanceContentService.Kind.MODS);
                    add.setText(
                            switch (type) {
                                case RESOURCE_PACKS -> "Ajouter un pack";
                                case MODS -> "Ajouter des mods";
                                case SHADERS -> "Ajouter un shader";
                            });
                    all.setAll(data.items());
                    applyFilter();
                    countChanged.accept(all.size());
                    list.setPlaceholder(
                            new Label(
                                    editable
                                            ? "Aucun résultat · Dépose des fichiers ici pour les"
                                                  + " ajouter."
                                            : "Aucun mod trouvé."));
                    list.setPrefHeight(Math.max(144, Math.min(540, all.size() * 88 + 12)));
                    controls(true);
                    watch(id, type, request);
                    status.setText(
                            switch (type) {
                                case MODS ->
                                        editable
                                                ? ""
                                                : "Mods gérés par Cookies Studio · Lecture seule";
                                case RESOURCE_PACKS ->
                                        "Les packs actifs sont classés du plus prioritaire au moins"
                                            + " prioritaire.";
                                case SHADERS ->
                                        canActivate
                                                ? "Moteur détecté · " + data.engine()
                                                : "Aucun moteur unique détecté. Active Iris, Oculus"
                                                      + " ou OptiFine dans une instance"
                                                      + " compatible.";
                            });
                });
        task.setOnFailed(
                e -> {
                    if (request == generation) {
                        list.setPlaceholder(new Label("Contenus indisponibles"));
                        status.setText(task.getException().getMessage());
                    }
                });
        worker(task, "instance-content-list");
    }

    private HBox row(InstanceContentService.Item item) {
        var badge =
                new Label(
                        kind == InstanceContentService.Kind.MODS
                                ? "M"
                                : kind == InstanceContentService.Kind.SHADERS ? "S" : "R");
        badge.getStyleClass().add("card-title");
        var icon = new StackPane(badge);
        icon.setMinSize(48, 48);
        icon.setPrefSize(48, 48);
        icon.setMaxSize(48, 48);
        icon.getStyleClass().add("content-icon");
        var image = icons.get(item);
        if (image != null) {
            var view = new ImageView(image);
            view.setFitWidth(48);
            view.setFitHeight(48);
            view.setPreserveRatio(true);
            icon.getChildren().setAll(view);
        }
        var name = new Label(item.name());
        name.getStyleClass().add("card-title");
        name.setMinWidth(0);
        String meta =
                java.util.stream.Stream.of(
                                item.version(),
                                item.author(),
                                editable ? (item.disabled() ? "Inactif" : "Actif") : "",
                                item.warning())
                        .filter(value -> !value.isBlank())
                        .collect(java.util.stream.Collectors.joining("   ·   "));
        var info = new Label(meta);
        info.getStyleClass().add("muted");
        info.setMinWidth(0);
        var text = new VBox(3, name, info);
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);
        if (!item.description().isBlank()) {
            var description = new Label(item.description().replaceAll("\\s+", " "));
            description.setMinWidth(0);
            description.getStyleClass().add("muted");
            text.getChildren().add(description);
        }
        Tooltip.install(text, new Tooltip(item.file() + "\n" + meta + "\n" + item.description()));
        var row = new HBox(14, icon, text);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("content-row");
        if (!editable) return row;
        String id = instanceId;
        var type = kind;
        var toggle = new ToggleButton();
        toggle.getStyleClass().add("pack-switch");
        toggle.setAccessibleText("Activer " + item.name());
        toggle.setSelected(!item.disabled());
        toggle.setDisable(!canActivate);
        var thumb = new javafx.scene.shape.Circle(7);
        thumb.getStyleClass().add("switch-thumb");
        thumb.setTranslateX(item.disabled() ? -9 : 9);
        toggle.setGraphic(thumb);
        toggle.setOnAction(
                e -> {
                    boolean active = toggle.isSelected();
                    if (active
                            && !item.warning().isBlank()
                            && !confirm(item.warning() + "\nActiver ce fichier ?")) {
                        toggle.setSelected(false);
                        return;
                    }
                    var motion =
                            new javafx.animation.TranslateTransition(
                                    javafx.util.Duration.millis(
                                            ThemeService.reducedMotion() ? 1 : 140),
                                    thumb);
                    motion.setToX(active ? 9 : -9);
                    motion.play();
                    mutate(
                            p -> {
                                if (type == InstanceContentService.Kind.MODS)
                                    service.toggle(id, item.file());
                                else service.activate(id, type, item.file(), active, 0);
                            });
                });
        var menu = new MenuButton("•••");
        menu.setAccessibleText("Actions de " + item.name());
        if (type == InstanceContentService.Kind.RESOURCE_PACKS && !item.disabled()) {
            for (int direction : new int[] {1, -1}) {
                var change = new MenuItem(direction > 0 ? "Monter" : "Descendre");
                change.setDisable(
                        all.stream()
                                .noneMatch(
                                        i ->
                                                !i.disabled()
                                                        && (i.priority() - item.priority())
                                                                        * direction
                                                                > 0));
                change.setOnAction(
                        e -> mutate(p -> service.activate(id, type, item.file(), true, direction)));
                menu.getItems().add(change);
            }
        }
        var remove = new MenuItem("Retirer");
        remove.setOnAction(
                e -> {
                    if (confirm(
                            "Retirer « "
                                    + item.file()
                                    + " » ? Une copie sera conservée dans"
                                    + " .cookiecore-content-backups."))
                        mutate(p -> service.remove(id, type, item.file()));
                });
        menu.getItems().add(remove);
        row.getChildren().addAll(toggle, menu);
        return row;
    }

    private boolean confirm(String message) {
        var alert =
                new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.OK, ButtonType.CANCEL);
        alert.initOwner(getScene().getWindow());
        ThemeService.attach(alert);
        return alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private void importFiles(List<File> files) {
        String id = instanceId;
        var type = kind;
        if (editable && !mutating)
            mutate(p -> service.add(id, type, files.stream().map(File::toPath).toList(), p));
    }

    private void addFiles() {
        String id = instanceId;
        var type = kind;
        if (id == null || type == null) return;
        var chooser = new FileChooser();
        chooser.getExtensionFilters()
                .add(
                        new FileChooser.ExtensionFilter(
                                type == InstanceContentService.Kind.MODS
                                        ? "Mods JAR"
                                        : "Archives ZIP",
                                type == InstanceContentService.Kind.MODS ? "*.jar" : "*.zip"));
        var files = chooser.showOpenMultipleDialog(getScene().getWindow());
        if (files != null)
            mutate(p -> service.add(id, type, files.stream().map(File::toPath).toList(), p));
    }

    @FunctionalInterface
    private interface Operation {
        void run(InstanceFiles.Progress progress) throws Exception;
    }

    private void mutate(Operation operation) {
        if (mutating) return;
        mutating = true;
        status.setText("Modification des contenus en cours…");
        controls(false);
        progress.setVisible(true);
        progress.setManaged(true);
        Task<Void> task =
                new Task<>() {
                    protected Void call() throws Exception {
                        operation.run(
                                (step, done, total) -> {
                                    updateMessage(step);
                                    updateProgress(total > 0 ? done : -1, total > 0 ? total : 1);
                                });
                        return null;
                    }
                };
        progress.progressProperty().bind(task.progressProperty());
        task.setOnSucceeded(
                e -> {
                    finish();
                    if (getScene() != null) load();
                });
        task.setOnFailed(
                e -> {
                    finish();
                    list.refresh();
                    status.setText("Opération impossible : " + task.getException().getMessage());
                });
        worker(task, "instance-content-change");
    }

    private void finish() {
        mutating = false;
        progress.progressProperty().unbind();
        progress.setVisible(false);
        progress.setManaged(false);
        controls(instanceId != null);
    }

    private static void worker(Task<?> task, String name) {
        var thread = new Thread(task, name);
        thread.setDaemon(name.endsWith("list"));
        thread.start();
    }
}
