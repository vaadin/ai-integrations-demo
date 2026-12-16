package com.vaadin.demo.nordicsupply.ui.views;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentEvent;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.HasLabel;
import com.vaadin.flow.component.HasValue;
import com.vaadin.flow.component.ItemLabelGenerator;
import com.vaadin.flow.component.ai.common.ValueSource;
import com.vaadin.flow.component.ai.form.FormAiController;
import com.vaadin.flow.component.ai.form.ValueOptions;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.formlayout.FormLayout.FormRow;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.radiobutton.RadioButtonGroup;
import com.vaadin.flow.component.radiobutton.RadioGroupVariant;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.BigDecimalField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.binder.BinderValidationStatus;
import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.local.ValueSignal;
import org.springframework.data.domain.PageRequest;
import org.springframework.util.StringUtils;

import com.vaadin.demo.nordicsupply.config.DemoClock;
import com.vaadin.demo.nordicsupply.data.CustomerContactRepository;
import com.vaadin.demo.nordicsupply.data.CustomerRepository;
import com.vaadin.demo.nordicsupply.data.SalesOrderRepository;
import com.vaadin.demo.nordicsupply.data.SearchTerms;
import com.vaadin.demo.nordicsupply.data.ShipmentRepository;
import com.vaadin.demo.nordicsupply.domain.ClaimType;
import com.vaadin.demo.nordicsupply.domain.Priority;
import com.vaadin.demo.nordicsupply.domain.RequestedResolution;

/**
 * The form for a new claim. A user fills it in by hand, or the AI fills it in from a customer message (see
 * {@link ClaimsView}).
 * <p>
 * AI wiring: {@link #aiController()} returns a {@link FormAiController} for the fields. {@code ClaimsView} passes it
 * to its {@code AiOrchestrator}. The controller gives the model tools that read and fill the fields.
 * {@code configureAi()} sets up the controller:
 * <ul>
 * <li>The options of each combo box. Their labels for the model contain the data that a message usually mentions,
 * such as a customer number, an email domain or a tracking number.</li>
 * <li>A description of each field whose label does not say enough.</li>
 * <li>Source tracking. The model reports the text of the message that it read each value from.</li>
 * </ul>
 * The fields are bound to a {@link Draft} with a {@link Binder}. The binder validates a value that the AI writes in
 * the same way as a value that a user enters.
 * <p>
 * Some fields depend on another field. The contact and order fields offer the contacts and orders of the selected
 * customer. The shipment field offers the shipments of the selected order. Each of these fields is disabled until the
 * field it depends on has a value. The system prompt in {@code ClaimsView} tells the model to fill the fields in this
 * order. When an order has exactly one shipment, the form selects it.
 * <p>
 * The Create button is enabled when the form is valid and the AI is not filling it in. The demo does not save claims.
 * Create shows a confirmation, clears the form and fires a {@link CreatedEvent}.
 * <p>
 * The form fires a {@link SourceEvent} with the source of the focused field's value, so that the view can highlight
 * the source in the message.
 */
class ClaimForm extends Div {

    /**
     * Fired when the focus moves to another field or the value of the focused field changes. The event has the source
     * that the AI reported for the value of the focused field. The source is empty when no field has the focus or
     * when the AI did not set the value.
     */
    static class SourceEvent extends ComponentEvent<ClaimForm> {

        private final ValueSource valueSource;

        SourceEvent(ClaimForm form, ValueSource valueSource) {
            super(form, false);
            this.valueSource = valueSource;
        }

        Optional<ValueSource> getValueSource() {
            return Optional.ofNullable(valueSource);
        }
    }

    /** Fired after the user created a claim. The form is already cleared when listeners run. */
    static class CreatedEvent extends ComponentEvent<ClaimForm> {

        private final String claim;

        CreatedEvent(ClaimForm form, String claim) {
            super(form, false);
            this.claim = claim;
        }

        /** Returns the created claim in the format of {@link ClaimForm#summary}. */
        String getClaim() {
            return claim;
        }
    }

    /**
     * The values of the form. The {@link Binder} binds each field to a property of this class by name. The
     * {@link FormAiController} gives the model the property name as the description of a field that has no
     * description from {@code describeField}.
     */
    public static class Draft {

        private CustomerRepository.Option customer;
        private CustomerContactRepository.Option reportedBy;
        private SalesOrderRepository.Option order;
        private ShipmentRepository.Option shipment;
        private ClaimType claimType;
        private Priority priority = Priority.NORMAL;
        private RequestedResolution requestedResolution;
        private LocalDate neededBy;
        private BigDecimal claimedAmount;
        private String description = "";

        public CustomerRepository.Option getCustomer() {
            return customer;
        }

        public void setCustomer(CustomerRepository.Option customer) {
            this.customer = customer;
        }

        public CustomerContactRepository.Option getReportedBy() {
            return reportedBy;
        }

        public void setReportedBy(CustomerContactRepository.Option reportedBy) {
            this.reportedBy = reportedBy;
        }

        public SalesOrderRepository.Option getOrder() {
            return order;
        }

        public void setOrder(SalesOrderRepository.Option order) {
            this.order = order;
        }

        public ShipmentRepository.Option getShipment() {
            return shipment;
        }

        public void setShipment(ShipmentRepository.Option shipment) {
            this.shipment = shipment;
        }

        public ClaimType getClaimType() {
            return claimType;
        }

        public void setClaimType(ClaimType claimType) {
            this.claimType = claimType;
        }

        public Priority getPriority() {
            return priority;
        }

        public void setPriority(Priority priority) {
            this.priority = priority;
        }

        public RequestedResolution getRequestedResolution() {
            return requestedResolution;
        }

        public void setRequestedResolution(RequestedResolution requestedResolution) {
            this.requestedResolution = requestedResolution;
        }

        public LocalDate getNeededBy() {
            return neededBy;
        }

        public void setNeededBy(LocalDate neededBy) {
            this.neededBy = neededBy;
        }

        public BigDecimal getClaimedAmount() {
            return claimedAmount;
        }

        public void setClaimedAmount(BigDecimal claimedAmount) {
            this.claimedAmount = claimedAmount;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }
    }

    /** The maximum length of a description. It is the size of the {@code description} column of the claims table. */
    static final int DESCRIPTION_LENGTH = 1000;

    private final ComboBox<CustomerRepository.Option> customer = new ComboBox<>("Customer");
    private final ComboBox<CustomerContactRepository.Option> reportedBy = new ComboBox<>("Reported By");
    private final ComboBox<SalesOrderRepository.Option> order = new ComboBox<>("Order");
    private final ComboBox<ShipmentRepository.Option> shipment = new ComboBox<>("Shipment");
    private final Select<ClaimType> claimType = new Select<>();
    private final RadioButtonGroup<Priority> priority = new RadioButtonGroup<>("Priority");
    private final Select<RequestedResolution> requestedResolution = new Select<>();
    private final DatePicker neededBy = new DatePicker("Needed By");
    private final BigDecimalField claimedAmount = new BigDecimalField("Claimed Amount");
    private final TextArea description = new TextArea("Description");

    private final FormLayout fields = new FormLayout();
    private final Binder<Draft> binder = new Binder<>(Draft.class);
    private final Locale locale = getLocale();

    private final transient CustomerRepository customers;
    private final transient CustomerContactRepository contacts;
    private final transient SalesOrderRepository orders;
    private final transient ShipmentRepository shipments;
    private final List<String> countries;

    /** Connects the fields to the AI orchestrator. It also stores the source of each value that the AI set. */
    private final FormAiController controller;

    /** The field that has the focus, or {@code null}. The form reports the source of this field's value. */
    private HasValue<?, ?> focused;

    /** Whether an AI request changed a field since the form was last cleared. */
    private final ValueSignal<Boolean> filledByAi = new ValueSignal<>(false);

    /**
     * @param countries the countries of the selected demo user's region. The customer field offers only customers
     *     from these countries.
     * @param filling whether an AI request is filling in the form. The Create button is disabled during that time.
     */
    ClaimForm(
            CustomerRepository customers,
            CustomerContactRepository contacts,
            SalesOrderRepository orders,
            ShipmentRepository shipments,
            List<String> countries,
            Signal<Boolean> filling) {
        this.customers = customers;
        this.contacts = contacts;
        this.orders = orders;
        this.shipments = shipments;
        this.countries = List.copyOf(countries);
        addClassName("claim-form");

        configureFields();
        bindFields();
        cascade();
        followFocus();

        // The layout has six columns. A row has two fields, three fields, or the description alone.
        fields.setAutoResponsive(true);
        fields.setExpandColumns(true);
        fields.setExpandFields(true);
        fields.setMaxColumns(6);
        fields.setColumnWidth("5rem");
        var parties = new FormRow();
        parties.add(customer, 3);
        parties.add(reportedBy, 3);
        var delivery = new FormRow();
        delivery.add(order, 3);
        delivery.add(shipment, 3);
        var complaint = new FormRow();
        complaint.add(claimType, 3);
        complaint.add(priority, 3);
        var request = new FormRow();
        request.add(requestedResolution, 2);
        request.add(neededBy, 2);
        request.add(claimedAmount, 2);
        var text = new FormRow();
        text.add(description, 6);
        fields.add(parties, delivery, complaint, request, text);
        controller = new FormAiController(fields, binder);
        configureAi();

        var create = new Button("Create Claim", e -> create());
        create.addThemeVariants(ButtonVariant.PRIMARY, ButtonVariant.LARGE);
        create.addClassName("create");
        create.setWidthFull();
        // Create is enabled when the binder reports no validation error and no AI request is running.
        var valid = binder.validationStatusSignal().map(BinderValidationStatus::isOk);
        create.bindEnabled(Signal.computed(() -> valid.get() && !filling.get()));
        add(fields, create);
    }

    /**
     * Returns the controller that connects this form to an AI orchestrator. Pass it to
     * {@code AiOrchestrator.Builder.withController}. The controller gives the model the tools that read and fill the
     * fields. It keeps the state of one running request, so use it for one orchestrator only.
     */
    FormAiController aiController() {
        return controller;
    }

    private void configureAi() {
        controller.setSourceTrackingEnabled(true);
        // The popover of a field's AI badge shows the model's reasoning and the text that it read the value from.
        controller.setFieldMarkerPopoverContentProvider(change -> change.getFieldSource()
                .filter(source -> !source.extracts().isEmpty())
                .map(ClaimForm::sourceSummary)
                .orElse(null));
        // The controller calls this listener for each field that an AI request changed. When that field has the
        // focus, the form reports the source of the new value.
        controller.addFieldValueChangeListener(e -> {
            filledByAi.set(true);
            if (e.getField() == focused) {
                showSource();
            }
        });
        controller
                .fieldValueOptions(ValueOptions.forField(customer)
                        .options((filter, limit) ->
                                customers.options(SearchTerms.like(filter), countries, PageRequest.of(0, limit)))
                        .itemLabelGenerator(ClaimForm::customerForTheModel))
                .fieldValueOptions(offered(reportedBy, ClaimForm::contactForTheModel))
                .fieldValueOptions(offered(order, ClaimForm::orderForTheModel))
                .fieldValueOptions(offered(shipment, ClaimForm::shipmentForTheModel))
                .describeField(
                        customer,
                        "The retail customer the message comes from. Search by the sender's mail domain, the shop's"
                                + " name or city, or a customer number; each option shows the customer's number, city"
                                + " and mail domain.")
                .describeField(reportedBy, "The person at the customer who reported the problem, usually the sender.")
                .describeField(
                        order,
                        "The customer's order the claim is about: match the order number, or the customer's own"
                                + " reference for it (a PO number), or when it was placed.")
                .describeField(
                        shipment,
                        "The delivery of that order the problem came with: match the shipment number, the tracking"
                                + " number, the carrier or the delivery date.")
                .describeField(
                        priority,
                        "Urgent only when the customer's business is at a standstill until it is fixed; High when"
                                + " the resolution is needed within about a week, or for a season or event about to"
                                + " start; Low for a minor issue with no deadline; otherwise Normal.")
                .describeField(
                        neededBy,
                        "The date the customer needs the resolution by: the date the message gives, or one it implies,"
                                + " such as the start of a season or a campaign. When it gives none, estimate one from"
                                + " how urgent it is, counting from the date the message was sent. Never a date"
                                + " before today.")
                .describeField(
                        claimedAmount,
                        "The amount claimed in euros, as a sum of money: the amount the message states, the value"
                                + " of the affected goods at the prices it quotes, or a share of the order it asks"
                                + " for, taken from the order's net value. When it gives neither an amount nor"
                                + " prices, estimate the value of the affected goods from the order's net value.")
                .describeField(
                        description,
                        "A summary of the complaint for the claims team, in English whatever the language of the"
                                + " message: what is affected and how many, what happened, and what the customer asks"
                                + " for. Leave out personal details the claim does not need: no phone numbers, and no"
                                + " names but the reporter's. At most " + DESCRIPTION_LENGTH + " characters.");
    }

    /** Resets all fields to the values of a new {@link Draft}. The priority is then Normal. */
    void clear() {
        binder.readBean(new Draft());
        filledByAi.set(false);
    }

    /**
     * Returns a signal that is {@code true} after an AI request changed a field, and {@code false} after the form was
     * cleared.
     */
    Signal<Boolean> filledByAi() {
        return filledByAi.asReadonly();
    }

    private void configureFields() {
        customer.setId("customer");
        customer.setPlaceholder("Select Customer");
        customer.setItemLabelGenerator(CustomerRepository.Option::name);
        customer.setItemsPageable((page, filter) -> customers.options(SearchTerms.like(filter), countries, page));

        reportedBy.setId("reported-by");
        reportedBy.setItemLabelGenerator(CustomerContactRepository.Option::name);

        order.setId("order");
        order.setPlaceholder("Select Order");
        order.setItemLabelGenerator(SalesOrderRepository.Option::orderNumber);

        shipment.setId("shipment");
        shipment.setPlaceholder("Select Shipment");
        shipment.setItemLabelGenerator(ShipmentRepository.Option::shipmentNumber);

        claimType.setId("claim-type");
        claimType.setLabel("Claim Type");
        claimType.setPlaceholder("Select Claim Type");
        claimType.setItems(ClaimType.values());
        claimType.setItemLabelGenerator(ClaimForm::label);

        priority.setId("priority");
        // The aura-surface class makes the group an Aura surface, like a field. The background of the segments
        // then has the surface colour of the fields (see segmented.css).
        priority.addClassNames("segmented", "aura-surface");
        priority.addThemeVariants(RadioGroupVariant.AURA_HORIZONTAL);
        priority.setItems(Priority.values());
        priority.setItemLabelGenerator(ClaimForm::label);

        requestedResolution.setId("requested-resolution");
        requestedResolution.setLabel("Requested Resolution");
        requestedResolution.setPlaceholder("Select Resolution");
        requestedResolution.setItems(RequestedResolution.values());
        requestedResolution.setItemLabelGenerator(ClaimForm::label);
        requestedResolution.setEmptySelectionAllowed(true);
        requestedResolution.setEmptySelectionCaption("None");

        neededBy.setId("needed-by");
        neededBy.setPlaceholder("Choose Date");
        // The earliest date is the demo's current date, which is the fixed date of the bundled dataset. When the AI
        // writes an earlier date, the form filler returns the validation error to the model. The model can then
        // correct the date in the same request.
        neededBy.setMin(LocalDate.now(DemoClock.CLOCK));
        // Dates use the ISO format, like the tables in the other views.
        neededBy.setI18n(new DatePicker.DatePickerI18n()
                .setDateFormat("yyyy-MM-dd")
                .setMinErrorMessage("The date cannot be in the past"));

        claimedAmount.setId("claimed-amount");
        claimedAmount.setPrefixComponent(new Span("€"));
        var twoDecimals = NumberFormat.getNumberInstance(locale);
        twoDecimals.setMinimumFractionDigits(2);
        claimedAmount.setPlaceholder(twoDecimals.format(0));

        description.setId("description");
        description.setPlaceholder("Write Description");
        description.setMaxLength(DESCRIPTION_LENGTH);
        description.setMinRows(3);
    }

    private void bindFields() {
        binder.forField(customer).asRequired("Choose the customer").bind("customer");
        binder.forField(reportedBy).bind("reportedBy");
        binder.forField(order).bind("order");
        binder.forField(shipment).bind("shipment");
        binder.forField(claimType).asRequired("Choose what the claim is about").bind("claimType");
        binder.forField(priority).asRequired("Choose a priority").bind("priority");
        binder.forField(requestedResolution).bind("requestedResolution");
        binder.forField(neededBy).bind("neededBy");
        binder.forField(claimedAmount)
                .withValidator(amount -> amount == null || amount.signum() >= 0, "The amount cannot be negative")
                .withValidator(amount -> amount == null || amount.scale() <= 2, "Use at most two decimals")
                .bind("claimedAmount");
        binder.forField(description).bind("description");
        clear();
    }

    /**
     * Sets up the dependent fields. The contact and order fields offer the contacts and orders of the selected
     * customer. The shipment field offers the shipments of the selected order.
     */
    private void cascade() {
        offer(reportedBy, List.of(), false);
        offer(order, List.of(), false);
        offer(shipment, List.of(), false);
        customer.addValueChangeListener(e -> {
            var chosen = e.getValue();
            offer(reportedBy, contactsOf(chosen), chosen != null);
            offer(order, ordersOf(chosen), chosen != null);
        });
        // When the order has exactly one shipment, the form selects it.
        order.addValueChangeListener(e -> {
            var delivered = shipmentsOf(e.getValue());
            offer(shipment, delivered, e.getValue() != null);
            if (delivered.size() == 1) {
                shipment.setValue(delivered.getFirst());
            }
        });
    }

    /** Clears a dependent field, sets its items, and enables or disables it. */
    private static <T> void offer(ComboBox<T> field, List<T> items, boolean enabled) {
        field.clear();
        field.setItems(items);
        field.setEnabled(enabled);
    }

    /**
     * Creates the options that the AI can select in a dependent field. They are the items that the combo box holds at
     * the time of the lookup, so they change with the selected customer or order. The model sees each item with the
     * given label and can filter the items by it.
     */
    private static <T> ValueOptions<T> offered(ComboBox<T> field, ItemLabelGenerator<T> label) {
        return ValueOptions.forField(field)
                .options((filter, limit) ->
                        matching(field.getListDataView().getItems().toList(), filter, limit, label))
                .itemLabelGenerator(label);
    }

    private List<CustomerContactRepository.Option> contactsOf(CustomerRepository.Option customer) {
        return customer == null ? List.of() : contacts.optionsOf(customer.id());
    }

    private List<SalesOrderRepository.Option> ordersOf(CustomerRepository.Option customer) {
        return customer == null ? List.of() : orders.optionsOf(customer.id());
    }

    private List<ShipmentRepository.Option> shipmentsOf(SalesOrderRepository.Option order) {
        return order == null ? List.of() : shipments.optionsOf(order.id());
    }

    private void create() {
        var draft = new Draft();
        if (!binder.writeBeanIfValid(draft)) {
            return;
        }
        var confirmation = Notification.show(confirmation(draft, locale));
        confirmation.addThemeVariants(NotificationVariant.SUCCESS);
        var created = summary();
        clear();
        fireEvent(new CreatedEvent(this, created));
    }

    /**
     * Returns the current values as text, one line per non-empty field in the format {@code Label: value}. The form
     * does not have to be valid. The activity log stores this text for the values that the AI filled in and for a
     * claim that the user created.
     */
    String summary() {
        var lines = new ArrayList<String>();
        shown(lines, customer, customer.getItemLabelGenerator());
        shown(lines, reportedBy, reportedBy.getItemLabelGenerator());
        shown(lines, order, order.getItemLabelGenerator());
        shown(lines, shipment, shipment.getItemLabelGenerator());
        shown(lines, claimType, claimType.getItemLabelGenerator());
        shown(lines, priority, priority.getItemLabelGenerator());
        shown(lines, requestedResolution, requestedResolution.getItemLabelGenerator());
        shown(lines, neededBy, LocalDate::toString);
        shown(lines, claimedAmount, BigDecimal::toPlainString);
        shown(lines, description, Function.identity());
        return String.join("\n", lines);
    }

    /** Adds a line to {@link #summary} for a field that is not empty. {@code shown} converts the value to text. */
    private static <V, F extends HasValue<?, V> & HasLabel> void shown(
            List<String> lines, F field, Function<V, String> shown) {
        if (!field.isEmpty()) {
            lines.add(field.getLabel() + ": " + shown.apply(field.getValue()));
        }
    }

    /** Adds a listener for the source of the focused field's value. See {@link SourceEvent}. */
    Registration addSourceListener(ComponentEventListener<SourceEvent> listener) {
        return addListener(SourceEvent.class, listener);
    }

    /** Adds a listener that runs after the user created a claim. See {@link CreatedEvent}. */
    Registration addCreatedListener(ComponentEventListener<CreatedEvent> listener) {
        return addListener(CreatedEvent.class, listener);
    }

    /**
     * Tracks which bound field has the focus, and fires a {@link SourceEvent} with the source of its value. The form
     * listens to the DOM events {@code focusin} and {@code focusout}, because every field fires them, including the
     * radio button group. The form also fires the event when the value of the focused field changes, because a value
     * that the user edited has no AI source.
     */
    private void followFocus() {
        binder.getFields().forEach(field -> {
            var element = ((Component) field).getElement();
            element.addEventListener("focusin", e -> {
                focused = field;
                showSource();
            });
            element.addEventListener("focusout", e -> {
                if (focused == field) {
                    focused = null;
                    showSource();
                }
            });
            field.addValueChangeListener(e -> {
                if (focused == field) {
                    showSource();
                }
            });
        });
    }

    private void showSource() {
        var source = focused == null ? null : controller.getFieldSource(focused).orElse(null);
        fireEvent(new SourceEvent(this, source));
    }

    /** Returns the notification text that Create shows: the customer, the claim type, the priority and the amount. */
    static String confirmation(Draft draft, Locale locale) {
        var amount = draft.getClaimedAmount() == null
                ? ""
                : ", " + NumberFormat.getCurrencyInstance(locale).format(draft.getClaimedAmount());
        return "Claim created for " + draft.getCustomer().name() + ": " + label(draft.getClaimType()) + ", "
                + label(draft.getPriority()).toLowerCase(locale) + " priority" + amount
                + ". The demo does not save claims, so the form starts over.";
    }

    /**
     * Creates the popover content for a value: the model's reasoning, when it gave one, and then each snippet in
     * quotation marks on its own line.
     */
    private static Component sourceSummary(ValueSource source) {
        var summary = new Div();
        summary.addClassName("source-extracts");
        ValueSources.reasoning(source).ifPresent(reasoning -> {
            var paragraph = new Div(reasoning);
            paragraph.addClassName("source-reasoning");
            summary.add(paragraph);
        });
        ValueSources.snippets(source).forEach(extract -> summary.add(new Div("“" + extract.text() + "”")));
        return summary;
    }

    /**
     * Returns the display text of an enum constant, for example "Missing items" for {@code MISSING_ITEMS}. Returns an
     * empty string for {@code null}.
     */
    static String label(Enum<?> constant) {
        if (constant == null) {
            return "";
        }
        return StringUtils.capitalize(constant.name().replace('_', ' ').toLowerCase(Locale.ROOT));
    }

    /** Returns the options whose model label contains the filter, ignoring case. An empty filter matches all. */
    private static <T> List<T> matching(List<T> options, String filter, int limit, Function<T, String> label) {
        var term = filter == null ? "" : filter.strip().toLowerCase(Locale.ROOT);
        return options.stream()
                .filter(option -> label.apply(option).toLowerCase(Locale.ROOT).contains(term))
                .limit(limit)
                .toList();
    }

    private static String customerForTheModel(CustomerRepository.Option customer) {
        return customer.name() + " (" + customer.customerNumber() + ", " + customer.city() + ", @"
                + customer.emailDomain() + ")";
    }

    private static String contactForTheModel(CustomerContactRepository.Option contact) {
        return contact.name() + " (" + contact.role() + ", " + contact.email() + ")";
    }

    private static String orderForTheModel(SalesOrderRepository.Option order) {
        var reference = order.customerReference() == null ? "" : ", customer reference " + order.customerReference();
        var delivered = order.lastDeliveredAt() == null
                ? ", not delivered"
                : ", delivered " + order.lastDeliveredAt().toLocalDate();
        return order.orderNumber() + " (placed " + order.placedAt().toLocalDate() + ", promised "
                + order.promisedDeliveryDate() + delivered + ", net EUR "
                + order.totalNet().toPlainString()
                + reference + ")";
    }

    private static String shipmentForTheModel(ShipmentRepository.Option shipment) {
        var delivered = shipment.deliveredAt() == null
                ? ", not delivered"
                : ", delivered " + shipment.deliveredAt().toLocalDate();
        return shipment.shipmentNumber() + " (" + shipment.carrier() + ", tracking " + shipment.trackingNumber()
                + ", shipped " + shipment.shippedAt().toLocalDate() + delivered + ", " + shipment.palletCount()
                + " pallets)";
    }
}
