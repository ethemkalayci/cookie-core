package be.cookies.studio.core.controller;

import be.cookies.studio.core.model.NewsItem;
import be.cookies.studio.core.service.NewsService;
import javafx.application.HostServices;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Group;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.TilePane;
import org.girod.javafx.svgimage.SVGLoader;
import javafx.scene.layout.VBox;
import javafx.scene.layout.Region;
import be.cookies.studio.core.service.NewsLoadResult;
import java.io.IOException;
import java.net.URL;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;

public class HomeController {
    private final boolean backgroundLoading;
    public HomeController() { this(true); }
    HomeController(boolean backgroundLoading) { this.backgroundLoading = backgroundLoading; }
    @FXML private Label welcomeLabel;
    @FXML private javafx.scene.layout.StackPane bannerPane;
    @FXML private Label lastInstanceSubtitle, lastInstanceName, lastInstanceVersions, lastInstanceDate, lastInstanceStatus;
    @FXML private Button lastInstancePlay;
    private be.cookies.studio.core.service.LastInstanceService.Entry lastEntry;
    private Runnable browseInstances = () -> {};
    private java.util.function.Consumer<Runnable> accountRequest;
    private boolean lastInstalled, launching;
    private be.cookies.studio.core.model.LocalInstance localLast;
    private java.time.Instant localLastAt;

    public void setInstanceActions(Runnable browse, java.util.function.Consumer<Runnable> account) {
        browseInstances = browse; accountRequest = account;
    }
    private void loadLastInstance() {
        if (!backgroundLoading) { showLastInstance(null); return; }
        lastInstancePlay.setDisable(true);
        Task<be.cookies.studio.core.service.LastInstanceService.Entry> task = new Task<>() {
            @Override protected be.cookies.studio.core.service.LastInstanceService.Entry call() throws Exception {
                var manager=new be.cookies.studio.core.service.InstanceManager();
                var saved=manager.last();
                if(saved.isPresent()){
                    var last=manager.get(saved.get().id());
                    if(last.official()!=null&&!published(last.official()))return null;
                    localLast=last;localLastAt=saved.get().at();
                    lastInstalled=manager.status(localLast,null).state()==be.cookies.studio.core.service.InstanceManager.State.INSTALLED;
                    return null;
                }
                var entry = new be.cookies.studio.core.service.LastInstanceService().load().orElse(null);
                if(entry!=null&&!published(entry.instance()))return null;
                lastInstalled = entry != null && new be.cookies.studio.core.service.PrismLauncherService()
                        .installedInstanceId(entry.instance()).isPresent();
                return entry;
            }
        };
        task.setOnSucceeded(e -> {if(localLast!=null)showLocalLast();else showLastInstance(task.getValue()); lastInstancePlay.setDisable(false); });
        task.setOnFailed(e -> {
            showLastInstance(null); lastInstanceStatus.setText("Historique indisponible. Lance une instance pour le recréer.");
            lastInstancePlay.setDisable(false);
        });
        startWorker(task, "home-last-instance");
    }
    private boolean published(be.cookies.studio.core.model.OfficialInstance item)throws Exception{
        return new be.cookies.studio.core.service.OfficialInstanceService().loadCatalog().instances().stream().anyMatch(i->i.getId()==item.getId());
    }
    void showLastInstance(be.cookies.studio.core.service.LastInstanceService.Entry entry) {
        lastEntry = entry;
        if (entry == null) {
            showLastImage(null);
            lastInstanceSubtitle.setText("TON AVENTURE COMMENCE ICI");
            lastInstanceName.setText("Choisis ton aventure");
            lastInstanceVersions.setText("Retrouve ici ta dernière instance après son premier lancement.");
            lastInstanceDate.setText(""); lastInstanceStatus.setText("");
            lastInstancePlay.setText("DÉCOUVRIR LES INSTANCES"); return;
        }
        var i = entry.instance();
        lastInstanceSubtitle.setText("DERNIÈRE INSTANCE LANCÉE"); lastInstanceName.setText(i.getName());
        String loader = i.getModLoader().name() + (i.getLoaderVersion() == null ? "" : " " + i.getLoaderVersion());
        lastInstanceVersions.setText("Minecraft " + i.getMinecraftVersion() + "  •  " + loader + "  •  Pack " + i.getModpackVersion());
        lastInstanceDate.setText("Dernier lancement demandé : " + java.time.format.DateTimeFormatter
                .ofPattern("dd/MM/yyyy à HH:mm").withZone(java.time.ZoneId.systemDefault()).format(entry.launchedAt()));
        lastInstanceStatus.setText(lastInstalled ? "" : "Instance absente ou modifiée — retrouve-la dans Instances.");
        lastInstancePlay.setText(lastInstalled ? "REJOUER" : "VOIR LES INSTANCES");
        showInstanceImage(i.getImagePath(), i);
    }
    private void showLocalLast(){
        lastInstanceSubtitle.setText("DERNIÈRE INSTANCE LANCÉE");lastInstanceName.setText(localLast.name());
        lastInstanceVersions.setText("Minecraft "+localLast.minecraft()+" · "+localLast.loader()+" "+java.util.Objects.toString(localLast.loaderVersion(),"")+" · "+(localLast.official()==null?"Personnelle":"Pack "+localLast.official().getModpackVersion()));
        lastInstanceDate.setText("Dernier lancement demandé : "+java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm").withZone(java.time.ZoneId.systemDefault()).format(localLastAt));
        lastInstanceStatus.setText(lastInstalled?"":"Emplacement indisponible ou récupération nécessaire — ouvre la bibliothèque locale.");
        lastInstancePlay.setText(lastInstalled?"REJOUER":"VOIR LES INSTANCES");showInstanceImage(localLast.image(), localLast.official());
    }
    private long artworkRequest;
    private void showInstanceImage(String path, be.cookies.studio.core.model.OfficialInstance official) {
        long request = ++artworkRequest;
        showLastImage(path);
        // Personal illustrations stay personal; old official inventory snapshots may have no image.
        if (!backgroundLoading || official == null || (path != null && path.startsWith("file:"))) return;
        Task<String> task = new Task<>() {
            @Override protected String call() throws Exception {
                var service = new be.cookies.studio.core.service.OfficialInstanceService();
                var cached = service.cachedCatalog();
                var catalog = cached.isPresent() ? cached.get() : service.loadCatalog();
                return catalog.instances().stream().filter(i -> i.getId() == official.getId())
                        .map(i -> i.getImagePath()).filter(p -> p != null && !p.isBlank())
                        .findFirst().orElse(official.getImagePath());
            }
        };
        task.setOnSucceeded(e -> {
            if (request == artworkRequest && task.getValue() != null && !task.getValue().isBlank())
                showLastImage(task.getValue());
        });
        // Keep the local illustration or fallback if the catalog is unavailable.
        startWorker(task, "home-instance-artwork");
    }
    private String artworkPath;
    private java.util.function.Consumer<String> artworkConsumer=path -> {};
    public void setArtworkConsumer(java.util.function.Consumer<String> consumer){artworkConsumer=consumer;consumer.accept(artworkPath);}
    private void showLastImage(String path){artworkPath=path;artworkConsumer.accept(path);}
    @FXML private void playLastInstance() {
        if (launching) return;
        if ((lastEntry == null && localLast == null) || !lastInstalled) { browseInstances.run(); return; }
        var instance = lastEntry==null?null:lastEntry.instance();
        launching = true; lastInstancePlay.setDisable(true); lastInstanceStatus.setText("Préparation du lancement…");
        Task<Boolean> task = new Task<>() {
            @Override protected Boolean call() throws Exception {
                var prism = new be.cookies.studio.core.service.PrismLauncherService();
                if (new be.cookies.studio.core.service.PrismAccountService(prism.getDataDirectory()).readSelected().isEmpty()) return false;
                var target=localLast!=null?localLast.official():instance;
                return be.cookies.studio.core.service.InstanceLaunch.start(localLast!=null?localLast.id():"cookiecore-official-"+instance.getId(),target,false,
                    (step,done,total)->updateMessage(step))!=be.cookies.studio.core.service.InstanceLaunch.Result.CONNECT;
            }
        };
        task.setOnSucceeded(e -> {
            launching = false; lastInstancePlay.setDisable(false);
            if (!task.getValue()) {
                lastInstanceStatus.setText("Connecte ton compte Minecraft pour jouer.");
                if (accountRequest != null) accountRequest.accept(this::playLastInstance);
            } else {
                if(localLast!=null){localLastAt=java.time.Instant.now();showLocalLast();}else{lastEntry = new be.cookies.studio.core.service.LastInstanceService.Entry(instance, java.time.Instant.now());showLastInstance(lastEntry);} lastInstanceStatus.setText("Lancement demandé à Prism.");
            }
        });
        task.setOnFailed(e -> {
            launching=false; lastInstancePlay.setDisable(false);
            lastInstanceStatus.setText("Lancement impossible : " + task.getException().getMessage());
        });
        task.messageProperty().addListener((o,a,b)->lastInstanceStatus.setText(b));
        startWorker(task, "home-launch");
    }
    private static void startWorker(Task<?> task, String name) {
        Thread worker = new Thread(task, name); worker.setDaemon(true); worker.start();
    }
    @FXML
    private Button newsButton;
    @FXML private javafx.scene.control.ScrollPane homeScrollPane;
    @FXML private VBox newsSection;
    @FXML
    private TilePane newsGrid;
    @FXML
    private Label newsStatusLabel;

    private HostServices hostServices;

    public void setHostServices(HostServices hostServices) {
        this.hostServices = hostServices;
    }

    @FXML
    private void initialize() {
        be.cookies.studio.core.ui.ViewSupport.hero(bannerPane);
        be.cookies.studio.core.ui.ViewSupport.cardHover(lastInstancePlay);
        be.cookies.studio.core.ui.ViewSupport.cardHover(newsButton);
        be.cookies.studio.core.ui.ViewSupport.collapseWhenEmpty(lastInstanceDate);
        be.cookies.studio.core.ui.ViewSupport.collapseWhenEmpty(lastInstanceStatus);
        newsButton.setGraphic(loadIcon("notification.svg"));
        newsButton.setOnAction(event -> {
            double available = ((Region) homeScrollPane.getContent()).getHeight() - homeScrollPane.getViewportBounds().getHeight();
            if (available > 0) homeScrollPane.setVvalue(Math.min(1, homeScrollPane.getContent().sceneToLocal(newsSection.localToScene(newsSection.getBoundsInLocal())).getMinY() / available));
        });
        lastInstanceName.maxWidthProperty().bind(javafx.beans.binding.Bindings.min(552, bannerPane.widthProperty().subtract(96)));
        lastInstanceVersions.maxWidthProperty().bind(javafx.beans.binding.Bindings.min(552, bannerPane.widthProperty().subtract(96)));
        lastInstanceStatus.maxWidthProperty().bind(javafx.beans.binding.Bindings.min(552, bannerPane.widthProperty().subtract(96)));
        Task<String> accountTask = new Task<>() {
            @Override protected String call() throws Exception {
                var prism = new be.cookies.studio.core.service.PrismLauncherService();
                return new be.cookies.studio.core.service.PrismAccountService(prism.getDataDirectory())
                        .readSelected().map(p -> "Bienvenue, " + p.name() + " !").orElse("Bienvenue ! Connecte ton compte Minecraft.");
            }
        };
        welcomeLabel.setText("Bienvenue !");
        accountTask.setOnSucceeded(e -> welcomeLabel.setText(accountTask.getValue()));
        accountTask.setOnFailed(e -> welcomeLabel.setText("Bienvenue ! Vérifie ton compte dans Prism."));
        Thread accountWorker = new Thread(accountTask, "home-account");
        accountWorker.setDaemon(true); if (backgroundLoading) accountWorker.start();
        loadLastInstance();
        if (backgroundLoading) loadNews();
    }


    private void showNewsStatus(String message) {
        newsStatusLabel.setText(message);
        newsStatusLabel.setVisible(true);
        newsStatusLabel.setManaged(true);
    }

    private void hideNewsStatus() {
        newsStatusLabel.setVisible(false);
        newsStatusLabel.setManaged(false);
    }

    private void loadNews() {

        showNewsStatus("Chargement des actualités…");

        NewsService newsService = new NewsService();

        Task<NewsLoadResult> task = new Task<>() {

            @Override
            protected NewsLoadResult call() throws Exception {
                return newsService.loadNews();
            }
        };


        task.setOnSucceeded(event -> {

            NewsLoadResult result = task.getValue();

            displayNews(result.news());

            if (result.news().isEmpty()) {

                showNewsStatus("Aucune actualité disponible.");

            } else if (result.fromCache()) {

                showNewsStatus(
                        "Mode hors ligne : dernières actualités enregistrées."
                );

            } else {

                hideNewsStatus();
            }
        });


        task.setOnFailed(event -> {

            newsGrid.getChildren().clear();

            showNewsStatus(
                    "Impossible de récupérer les actualités."
            );

            System.err.println(
                    "Échec du chargement des actualités :"
            );

            task.getException().printStackTrace();
        });

        Thread thread = new Thread(
                task,
                "cookie-core-news-loader"
        );

        thread.setDaemon(true);
        thread.start();
    }


    private void displayNews(List<NewsItem> news) {

        newsGrid.getChildren().clear();

        URL ressource = getClass().getResource("/view/newsCard.fxml");

        if (ressource == null) {
            System.err.println("newsCard.fxml introuvable !");
            return;
        }

        // Les publications sont ajoutées en fin de JSON : inverser aussi les
        // ex aequo, puis trier par date (tri stable).
        List<NewsItem> orderedNews = new ArrayList<>(news);
        Collections.reverse(orderedNews);
        orderedNews.sort(Comparator.comparing(NewsItem::getPublicationDate).reversed());

        for (NewsItem item : orderedNews) {

            FXMLLoader loader = new FXMLLoader(ressource);

            try {
                VBox card = loader.load();

                NewsCardController controller = loader.getController();

                controller.setHostServices(hostServices);
                controller.setNewsItem(item);

                newsGrid.getChildren().add(card);
            } catch (IOException e) {
                System.err.println(
                        "Erreur lors de l'affichage : " + item.getTitre()
                );
                e.printStackTrace();
            }
        }
    }

    private Group loadIcon(String fileName) {
        URL resource = getClass().getResource("/images/icones/" + fileName);

        if (resource == null) {
            throw new IllegalStateException("Icône introuvable : " + fileName);
        }

        try {
            var svg = SVGLoader.load(resource);

            var bounds = svg.getLayoutBounds();
            double scale = 20.0 / Math.max(
                    bounds.getWidth(),
                    bounds.getHeight()
            );

            svg.setScaleX(scale);
            svg.setScaleY(scale);

            Group icon = new Group(svg); icon.getStyleClass().add("theme-icon"); return icon;
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Impossible de charger " + fileName,
                    exception
            );
        }
    }
}


