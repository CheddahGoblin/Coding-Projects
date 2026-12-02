package tucker;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.stage.Window;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.time.format.DateTimeFormatter;
import java.util.Optional;



public class SearchWindow extends Stage {
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("h:mm a");

    private final DeliveryRepository repository;
    private final DeliveryService service;
    private final Runnable onDeliveryChanged; //reload dashboard after edit

    private String lastSearch = "";

    private final Button editButton = new Button("Edit Selected");
    private final TextField searchField = new TextField();
    private final Label statusLabel = new Label("Type a customer name and press enter");
    private final TableView<Delivery> table = new TableView<>();

    public SearchWindow(Window owner, DeliveryRepository repository, DeliveryService service, Runnable onDeliveryChanged){
        this.repository = repository;
        this.service = service;
        this.onDeliveryChanged = onDeliveryChanged;
        initOwner(owner);
        setTitle("Search Deliveries");

        Label title = new Label("Search Deliveries");
        title.setStyle("-fx-font-size: 24px; -fx-font-weight: bold;");
        Label hint = new Label("Searches every delivery by customer name");
        hint.setStyle("-fx-text-fill: #666;");

        searchField.setPromptText("Customer name");
        HBox.setHgrow(searchField, Priority.ALWAYS);
        Button searchButton = new Button("Search");
        searchButton.setDefaultButton(true);//press enter to search
        
        searchButton.setOnAction(e -> search());
        HBox searchBar = new HBox(8, searchField, searchButton);
        searchBar.setAlignment(Pos.CENTER_LEFT);
        
        VBox top = new VBox(8, new VBox(2,title,hint), searchBar);
        top.setPadding(new Insets(16));
        
        buildTable();//results table

        editButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
            editButton.setOnAction(e -> editSelected());
            Label editHint = new Label("Select a delivery then click edit or double click it");
            editHint.setStyle("-fx-text-fill: #777;");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            HBox bottom = new HBox(12, statusLabel, spacer, editHint, editButton);
            bottom.setAlignment(Pos.CENTER_LEFT);
            bottom.setPadding(new Insets(10,16,10,16));

            BorderPane root = new BorderPane();
            root.setTop(top);
            root.setCenter(table);
            root.setBottom(bottom);
            BorderPane.setMargin(table, new Insets(0, 16, 0, 16));

            setScene(new Scene(root,1000,560));
            setOnShown(e -> searchField.requestFocus());
    }
    private void buildTable(){
        TableColumn<Delivery,LocalDate> dateCol = new TableColumn<>("Date");
        dateCol.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().date()));
        dateCol.setCellFactory(col -> new TableCell<>(){
            @Override protected void updateItem(LocalDate d, boolean empty){
                super.updateItem(d, empty);
                setText(empty || d == null ? null : d.format(DATE_FMT));
            }

        });
        dateCol.setPrefWidth(140);
        dateCol.setSortType((TableColumn.SortType.DESCENDING));//sort in descending order

        TableColumn<Delivery, LocalTime> timeCol = new TableColumn<>("Time");
        timeCol.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().time()));
        timeCol.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(LocalTime t, boolean empty){
                super.updateItem(t, empty);
                setText(empty || t == null ? null : t.format(TIME_FMT));
            }
        });
        timeCol.setPrefWidth(80);

        TableColumn<Delivery, String> nameCol = new TableColumn<>("Name");
        nameCol.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().customerName()));
        nameCol.setComparator(String.CASE_INSENSITIVE_ORDER);
        nameCol.setPrefWidth(180);

        TableColumn<Delivery, String> addressCol = new TableColumn<>("Address");
        addressCol.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().address()));
        addressCol.setComparator(String.CASE_INSENSITIVE_ORDER);
        addressCol.setPrefWidth(200);

        TableColumn<Delivery, String> materialsCol = new TableColumn<>("Materials");
        materialsCol.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().materials()));
        materialsCol.setPrefWidth(260);
        materialsCol.setSortable(false);

        TableColumn<Delivery, String> deliveredCol = new TableColumn<>("Delivered");
        deliveredCol.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().isDelivered() ? "Yes" : "No"));
        deliveredCol.setPrefWidth(80);
        deliveredCol.setSortable(false);

        TableColumn<Delivery, String> paidCol = new TableColumn<>("Paid");
        paidCol.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().isPaid() ? "Yes" : "No"));
        paidCol.setPrefWidth(60);
        paidCol.setSortable(false);

        table.getColumns().addAll(List.of(dateCol, timeCol, nameCol, addressCol, materialsCol, deliveredCol, paidCol));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setItems(FXCollections.observableArrayList());
        table.setPlaceholder(new Label(""));
        table.getSortOrder().add(dateCol);

        // Double-click a row to edit it
        table.setRowFactory(tv -> {
            TableRow<Delivery> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) editSelected();
            });
            return row;
        });
    }

    private void search() {
        runSearch(searchField.getText().trim());
    }

    private void runSearch(String text){
        lastSearch = text;
        if(text.isEmpty()){
            table.getItems().clear();
            showStatus("Type a custmer name to search",false);
            return;
        }
        try{
            List<Delivery> results = repository.searchByCustomerName(text);
        table.getItems().setAll(results);
        table.sort(); // apply the current sort (newest first unless the user clicked a header)
        int n = results.size();
        showStatus(n == 0
            ? "No deliveries found for \"" + text + "\"."
            : n + (n == 1 ? " delivery" : " deliveries") + " found for \"" + text + "\".", false);
        } 
    catch (DatabaseException e) {
        table.getItems().clear();
        showStatus("Search failed: " + e.getMessage(), true);
        }
    }

    private void editSelected(){
        Delivery selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) return;

        Optional<Delivery> current;
        try {
            current = repository.findById(selected.id());
        } catch (DatabaseException e) {
            showStatus("Could not open that delivery: " + e.getMessage(), true);
            return;
        }
        if (current.isEmpty()) {
            runSearch(lastSearch);
            showStatus("That delivery no longer exists.", true);
            return;
        }

        new DeliveryDialog(this, service, current.get(), saved -> {
            onDeliveryChanged.run();  // refresh the dashboard
            runSearch(lastSearch);    // refresh these results
        }).show();
    }

    private void showStatus(String message, boolean isError) {
        statusLabel.setText(message);
        statusLabel.setStyle(isError ? "-fx-text-fill: #c62828;" : "-fx-text-fill: #333;");
    }
}
