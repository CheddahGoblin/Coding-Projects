package tucker;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.math.BigDecimal;
import java.util.List;
//products window, shows the products table
//double click a cell to change the value,enter saves, esc cancels
//offered shows or hides materials from the delivery add/edit window
//changes are saved directly to the DB
public class ProductsWindow extends Stage{
    private final ProductEditor editor;
    private final Label statusLabel = new Label();
    private final TableView<ProductRow> table = new TableView<>();

    public ProductsWindow(Window owner, ProductEditor editor){
        this.editor = editor;
        initOwner(owner);
        setTitle("Products/Price List");

        Label title = new Label("Products/Price List");
        title.setStyle("-fx-font-size: 24px; -fx-font-weight: bold");
        Label hint = new Label("Double-click a name or price to change it. updated prices apply to new deliveries only");
        hint.setStyle("-fx-text-fill: #666;");
        VBox top = new VBox(2, title, hint);
        top.setPadding(new Insets(16));

        buildTable();

        //adding product row
        TextField nameField = new TextField();
        nameField.setPromptText("New product name");
        HBox.setHgrow(nameField, Priority.ALWAYS);
        TextField priceField = new TextField();
        priceField.setPromptText("Price");
        priceField.setPrefWidth(140);
        Button addButton = new Button("Add Product");
        addButton.setDefaultButton(true);
        addButton.setStyle("-fx-background-color: #2e7d32; -fx-text-fill: white; -fx-font-weight: bold;");
        addButton.setOnAction(e -> {
            try{
                ProductRow added = editor.addProduct(
                    ProductValidator.cleanName(nameField.getText()),
                    ProductValidator.parsePrice(priceField.getText()));
                nameField.clear();
                priceField.clear();
                reload();
                table.getSelectionModel().select(
                    table.getItems().stream().filter(p -> p.id() == added.id()).findFirst().orElse(null));
                table.scrollTo(table.getSelectionModel().getSelectedIndex());
                setStatus("Added " + added.name() + ".", false);
            } catch (IllegalArgumentException | DatabaseException ex){
                setStatus(ex.getMessage(), true);
            }
        });
        HBox addBar = new HBox(8, new Label("Add:"), nameField, priceField, addButton);
        addBar.setAlignment(Pos.CENTER_LEFT);

        //remove/status
        Button removeButton = new Button("Remove Selected");
        removeButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        removeButton.setOnAction(e -> removeSelected());
        Region spacer = new Region();
        HBox.setHgrow(spacer,Priority.ALWAYS);
        HBox statusBar = new HBox(12, statusLabel, spacer, removeButton);
        statusBar.setAlignment(Pos.CENTER_LEFT);

        VBox bottom = new VBox(10, addBar, statusBar);
        bottom.setPadding(new Insets(10, 16, 14, 16));

        BorderPane root = new BorderPane();
        root.setTop(top);
        root.setCenter(table);
        root.setBottom(bottom);
        BorderPane.setMargin(table, new Insets(0, 16, 0, 16));
        setScene(new Scene(root, 640, 560));

        reload();
    }

    private void buildTable(){
        table.setEditable(true);
        
        TableColumn<ProductRow, String> nameCol = new TableColumn<>("Name");
        nameCol.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().name()));
        nameCol.setCellFactory(TextFieldTableCell.forTableColumn());
        nameCol.setOnEditCommit(e -> {
            ProductRow p = e.getRowValue();
            save(p, e.getNewValue(), p.priceText(), p.active());
        });
        nameCol.setPrefWidth(320);
        nameCol.setSortable(false);

        TableColumn<ProductRow, String> priceCol = new TableColumn<>("Price");
        priceCol.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().priceText()));
        priceCol.setCellFactory(TextFieldTableCell.forTableColumn());
        priceCol.setOnEditCommit(e -> {
            ProductRow p = e.getRowValue();
            save(p, p.name(), e.getNewValue(), p.active());
        });;
        priceCol.setStyle("-fx-alignment: CENTER_RIGHT;");
        priceCol.setPrefWidth(110);
        priceCol.setSortable(false);

        TableColumn<ProductRow, Boolean> activeCol = new TableColumn<>("Offered");
        activeCol.setCellValueFactory(c -> {
            ProductRow p = c.getValue();
            SimpleBooleanProperty property = new SimpleBooleanProperty(p.active());
            property.addListener((obs, was, now) -> Platform.runLater(() -> save(p, p.name(),p.priceText(), now)));
            return property;
        });
        activeCol.setCellFactory(CheckBoxTableCell.forTableColumn(activeCol));
        activeCol.setPrefWidth(80);
        activeCol.setSortable(false);

        table.getColumns().addAll(List.of(nameCol, priceCol, activeCol));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("No Products yet. Add one below"));
    }
    private void save(ProductRow old, String name, String priceText, boolean active){
        try{
            BigDecimal price = ProductValidator.parsePrice(priceText);
            String clean = ProductValidator.cleanName(name);
            boolean unchanged = clean.equals(old.name()) && price.compareTo(old.unitPrice()) == 0 && active == old.active();
            if(unchanged) return;
            editor.updateProduct(old.id(), clean, price, active);
            setStatus("Saved " + clean + ".", false);
        }catch(IllegalArgumentException | DatabaseException ex){
            setStatus(ex.getMessage(),true);
        }
        reload();
    }
    private void removeSelected(){
        ProductRow selected = table.getSelectionModel().getSelectedItem();
        if(selected == null) return;
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Are you sure you want to remove \"" + selected.name() + "\" from the price list?", ButtonType.YES, ButtonType.CANCEL );
        confirm.initOwner(this);
        confirm.setHeaderText("Remove product");
        if(confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.YES) return;
        try{
            editor.deleteProduct(selected.id());
            setStatus("Removed " + selected.name() + ".", false);
        }catch(DatabaseException ex){
            setStatus(ex.getMessage(), true);
        }
        reload();
    }
    private void reload(){
        try{
            table.setItems(FXCollections.observableArrayList(editor.findAllProducts()));
            table.refresh();
        }catch(DatabaseException ex){
            setStatus(ex.getMessage(), true);
        }
    }
    private void setStatus(String message, boolean error){
        statusLabel.setText(message);
        statusLabel.setStyle(error ? "-fx-text-fill: #c62828; -fx-font-weight: bold;" : "-fx-text-fill: #2e7d32;");
    }
}
