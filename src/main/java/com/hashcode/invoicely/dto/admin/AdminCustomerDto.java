package com.hashcode.invoicely.dto.admin;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminCustomerDto {

    @JsonProperty("company_id")
    private UUID companyId;

    @JsonProperty("account_id")
    private UUID accountId;

    @JsonProperty("company_name")
    private String companyName;

    private String subdomain;
    private String plan;

    @JsonProperty("owner_email")
    private String ownerEmail;

    @JsonProperty("currency_id")
    @Builder.Default
    private String currencyId = "USD";

    @JsonProperty("country_id")
    @Builder.Default
    private String countryId = "US";

    @JsonProperty("vat_number")
    private String vatNumber;

    @JsonProperty("gst_number")
    private String gstNumber;

    @JsonProperty("portal_domain")
    private String portalDomain;

    @Builder.Default
    private String status = "ACTIVE";

    @JsonProperty("users_count")
    private long usersCount;

    @JsonProperty("invoices_count")
    private long invoicesCount;

    @JsonProperty("total_invoiced")
    @Builder.Default
    private BigDecimal totalInvoiced = BigDecimal.ZERO;

    @JsonProperty("total_paid")
    @Builder.Default
    private BigDecimal totalPaid = BigDecimal.ZERO;

    @JsonProperty("outstanding_balance")
    @Builder.Default
    private BigDecimal outstandingBalance = BigDecimal.ZERO;

    @Builder.Default
    private BigDecimal mrr = BigDecimal.ZERO;

    @JsonProperty("created_at")
    private Long createdAt;

    @Builder.Default
    private List<CustomerInvoiceDto> invoices = new ArrayList<>();

    @Builder.Default
    private List<CustomerPaymentDto> payments = new ArrayList<>();

    @Builder.Default
    private List<CustomerQuoteDto> quotes = new ArrayList<>();

    @Builder.Default
    private List<CustomerClientDto> clients = new ArrayList<>();

    @JsonProperty("team_members")
    @Builder.Default
    private List<CustomerTeamMemberDto> teamMembers = new ArrayList<>();

    @JsonProperty("support_tickets")
    @Builder.Default
    private List<SupportTicketDto> supportTickets = new ArrayList<>();
}
