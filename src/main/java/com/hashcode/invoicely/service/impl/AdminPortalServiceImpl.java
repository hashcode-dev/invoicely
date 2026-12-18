package com.hashcode.invoicely.service.impl;

import com.hashcode.invoicely.config.security.JwtTokenProvider;
import com.hashcode.invoicely.dto.admin.*;
import com.hashcode.invoicely.entity.relational.*;
import com.hashcode.invoicely.repository.relational.*;
import com.hashcode.invoicely.service.AdminPortalService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminPortalServiceImpl implements AdminPortalService {

    private final CompanyRepository companyRepository;
    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final CompanyUserRepository companyUserRepository;
    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final SupportTicketRepository supportTicketRepository;
    private final SupportTicketMessageRepository supportTicketMessageRepository;
    private final PlatformAuditLogRepository platformAuditLogRepository;
    private final ClientRepository clientRepository;
    private final QuoteRepository quoteRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Override
    @Transactional(readOnly = true)
    public AdminMetricsDto getPlatformMetrics() {
        long totalTenants = companyRepository.count();
        long totalActiveUsers = userRepository.count();
        long totalInvoices = invoiceRepository.count();
        long openTickets = supportTicketRepository.countByStatus("OPEN");

        BigDecimal totalInvoicedAmount = invoiceRepository.findAll().stream()
                .map(InvoiceEntity::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalRevenueCollected = paymentRepository.findAll().stream()
                .map(PaymentEntity::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return AdminMetricsDto.builder()
                .totalTenants(totalTenants)
                .totalActiveUsers(totalActiveUsers)
                .totalInvoices(totalInvoices)
                .totalInvoicedAmount(totalInvoicedAmount)
                .totalRevenueCollected(totalRevenueCollected)
                .openTicketsCount(openTickets)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminCustomerDto> getAllCustomers(int page, int perPage) {
        Pageable pageable = PageRequest.of(Math.max(0, page - 1), Math.max(1, perPage));
        Page<CompanyEntity> companies = companyRepository.findAll(pageable);

        List<AdminCustomerDto> result = new ArrayList<>();
        for (CompanyEntity c : companies) {
            result.add(buildCustomerDto(c));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public AdminCustomerDto getCustomerDetails(UUID companyId) {
        CompanyEntity company = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalArgumentException("Company not found: " + companyId));
        return buildCustomerFullDetailsDto(company);
    }

    @Override
    @Transactional
    public String impersonateCustomer(UUID companyId, UUID adminUserId) {
        CompanyEntity company = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalArgumentException("Company not found: " + companyId));

        List<CompanyUserEntity> links = companyUserRepository.findByCompanyId(companyId);
        CompanyUserEntity targetUserLink = links.stream()
                .filter(CompanyUserEntity::isOwner)
                .findFirst()
                .orElseGet(() -> links.isEmpty() ? null : links.get(0));

        if (targetUserLink == null) {
            throw new IllegalStateException("No active users found for company: " + companyId);
        }

        UserEntity targetUser = userRepository.findById(targetUserLink.getUserId())
                .orElseThrow(() -> new IllegalStateException("Target user not found: " + targetUserLink.getUserId()));

        platformAuditLogRepository.save(PlatformAuditLogEntity.builder()
                .adminId(adminUserId != null ? adminUserId : targetUser.getId())
                .action("IMPERSONATE_TENANT")
                .targetAccountId(company.getAccountId())
                .targetCompanyId(company.getId())
                .details("Operator impersonated tenant owner: " + targetUser.getEmail())
                .build());

        return jwtTokenProvider.generateToken(targetUser.getId(), targetUser.getEmail(), company.getId(), company.getAccountId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupportTicketDto> getSupportTickets(String status, int page, int perPage) {
        Pageable pageable = PageRequest.of(Math.max(0, page - 1), Math.max(1, perPage));
        Page<SupportTicketEntity> pageResult;

        if (status != null && !status.isBlank() && !status.equalsIgnoreCase("ALL")) {
            pageResult = supportTicketRepository.findByStatusOrderByCreatedAtDesc(status.toUpperCase(), pageable);
        } else {
            pageResult = supportTicketRepository.findAll(pageable);
        }

        return pageResult.stream()
                .map(this::toTicketDto)
                .toList();
    }

    @Override
    @Transactional
    public SupportTicketDto createSupportTicket(
            UUID accountId, UUID companyId, UUID reporterUserId,
            String subject, String priority, String category, String initialMessage) {

        String ticketNumber = "TICK-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        SupportTicketEntity ticket = SupportTicketEntity.builder()
                .ticketNumber(ticketNumber)
                .accountId(accountId)
                .companyId(companyId)
                .reporterUserId(reporterUserId)
                .subject(subject != null ? subject.trim() : "Support Request")
                .status("OPEN")
                .priority(priority != null ? priority.toUpperCase() : "MEDIUM")
                .category(category != null ? category.toUpperCase() : "GENERAL")
                .build();
        ticket = supportTicketRepository.save(ticket);

        if (initialMessage != null && !initialMessage.isBlank()) {
            supportTicketMessageRepository.save(SupportTicketMessageEntity.builder()
                    .ticketId(ticket.getId())
                    .senderUserId(reporterUserId)
                    .isInternalNote(false)
                    .messageBody(initialMessage.trim())
                    .build());
        }

        return toTicketDto(ticket);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupportTicketMessageDto> getTicketMessages(UUID ticketId) {
        List<SupportTicketMessageEntity> messages = supportTicketMessageRepository.findByTicketIdOrderByCreatedAtAsc(ticketId);
        List<SupportTicketMessageDto> result = new ArrayList<>();

        for (SupportTicketMessageEntity m : messages) {
            String senderEmail = userRepository.findById(m.getSenderUserId())
                    .map(UserEntity::getEmail)
                    .orElse("Unknown");

            result.add(SupportTicketMessageDto.builder()
                    .id(m.getId())
                    .ticketId(m.getTicketId())
                    .senderUserId(m.getSenderUserId())
                    .senderEmail(senderEmail)
                    .isInternalNote(m.isInternalNote())
                    .messageBody(m.getMessageBody())
                    .createdAt(m.getCreatedAt() != null ? m.getCreatedAt().getEpochSecond() : null)
                    .build());
        }
        return result;
    }

    @Override
    @Transactional
    public SupportTicketMessageDto replyToTicket(
            UUID ticketId, UUID senderUserId, String messageBody, boolean isInternalNote, String newStatus) {

        SupportTicketEntity ticket = supportTicketRepository.findById(ticketId)
                .orElseThrow(() -> new IllegalArgumentException("Ticket not found: " + ticketId));

        SupportTicketMessageEntity message = SupportTicketMessageEntity.builder()
                .ticketId(ticketId)
                .senderUserId(senderUserId)
                .isInternalNote(isInternalNote)
                .messageBody(messageBody != null ? messageBody.trim() : "")
                .build();
        message = supportTicketMessageRepository.save(message);

        if (newStatus != null && !newStatus.isBlank()) {
            ticket.setStatus(newStatus.toUpperCase());
            if (newStatus.equalsIgnoreCase("RESOLVED") || newStatus.equalsIgnoreCase("CLOSED")) {
                ticket.setResolvedAt(Instant.now());
            }
            supportTicketRepository.save(ticket);
        }

        String senderEmail = userRepository.findById(senderUserId)
                .map(UserEntity::getEmail)
                .orElse("Operator");

        return SupportTicketMessageDto.builder()
                .id(message.getId())
                .ticketId(message.getTicketId())
                .senderUserId(message.getSenderUserId())
                .senderEmail(senderEmail)
                .isInternalNote(message.isInternalNote())
                .messageBody(message.getMessageBody())
                .createdAt(message.getCreatedAt() != null ? message.getCreatedAt().getEpochSecond() : null)
                .build();
    }

    private AdminCustomerDto buildCustomerDto(CompanyEntity c) {
        String plan = "free";
        if (c.getAccountId() != null) {
            plan = accountRepository.findById(c.getAccountId())
                    .map(AccountEntity::getPlan)
                    .orElse("free");
        }

        List<CompanyUserEntity> userLinks = companyUserRepository.findByCompanyId(c.getId());
        String ownerEmail = "None";
        for (CompanyUserEntity l : userLinks) {
            if (l.isOwner()) {
                ownerEmail = userRepository.findById(l.getUserId())
                        .map(UserEntity::getEmail)
                        .orElse("None");
                break;
            }
        }
        if (ownerEmail.equals("None") && !userLinks.isEmpty()) {
            ownerEmail = userRepository.findById(userLinks.get(0).getUserId())
                    .map(UserEntity::getEmail)
                    .orElse("None");
        }

        long invoiceCount = invoiceRepository.findAll().stream()
                .filter(i -> c.getId().equals(i.getCompanyId()))
                .count();

        BigDecimal totalInvoiced = invoiceRepository.findAll().stream()
                .filter(i -> c.getId().equals(i.getCompanyId()))
                .map(InvoiceEntity::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalPaid = paymentRepository.findAll().stream()
                .filter(p -> c.getId().equals(p.getCompanyId()))
                .map(PaymentEntity::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal balance = totalInvoiced.subtract(totalPaid);
        if (balance.compareTo(BigDecimal.ZERO) < 0) {
            balance = BigDecimal.ZERO;
        }

        BigDecimal mrr = BigDecimal.ZERO;
        if ("enterprise".equalsIgnoreCase(plan)) {
            mrr = new BigDecimal("299.00");
        } else if ("pro".equalsIgnoreCase(plan)) {
            mrr = new BigDecimal("49.00");
        }

        return AdminCustomerDto.builder()
                .companyId(c.getId())
                .accountId(c.getAccountId())
                .companyName(c.getCompanyName())
                .subdomain(c.getSubdomain())
                .currencyId(c.getCurrencyId() != null ? c.getCurrencyId() : "USD")
                .countryId(c.getCountryId() != null ? c.getCountryId() : "US")
                .vatNumber(c.getVatNumber())
                .gstNumber(c.getGstNumber())
                .portalDomain(c.getPortalDomain())
                .plan(plan)
                .status("ACTIVE")
                .ownerEmail(ownerEmail)
                .usersCount(userLinks.size())
                .invoicesCount(invoiceCount)
                .totalInvoiced(totalInvoiced)
                .totalPaid(totalPaid)
                .outstandingBalance(balance)
                .mrr(mrr)
                .createdAt(c.getCreatedAt() != null ? c.getCreatedAt().getEpochSecond() : null)
                .build();
    }

    private AdminCustomerDto buildCustomerFullDetailsDto(CompanyEntity c) {
        AdminCustomerDto dto = buildCustomerDto(c);

        // 1. Clients Lookup Map & Client DTOs
        List<ClientEntity> clientEntities = clientRepository.findByCompanyIdAndIsDeletedFalse(c.getId());
        Map<UUID, String> clientNameMap = new HashMap<>();
        List<CustomerClientDto> clientDtos = new ArrayList<>();
        for (ClientEntity cl : clientEntities) {
            clientNameMap.put(cl.getId(), cl.getName());
            clientDtos.add(CustomerClientDto.builder()
                    .id(cl.getId())
                    .name(cl.getName())
                    .clientNumber(cl.getClientNumber())
                    .phone(cl.getPhone())
                    .website(cl.getWebsite())
                    .balance(cl.getBalance() != null ? cl.getBalance() : BigDecimal.ZERO)
                    .paidToDate(cl.getPaidToDate() != null ? cl.getPaidToDate() : BigDecimal.ZERO)
                    .build());
        }
        dto.setClients(clientDtos);

        // 2. Invoices
        List<InvoiceEntity> invoiceEntities = invoiceRepository.findByCompanyId(c.getId());
        List<CustomerInvoiceDto> invoiceDtos = new ArrayList<>();
        BigDecimal totalInvoiced = BigDecimal.ZERO;
        BigDecimal totalPaid = BigDecimal.ZERO;
        BigDecimal totalBalance = BigDecimal.ZERO;

        for (InvoiceEntity inv : invoiceEntities) {
            String clientName = inv.getClientId() != null ? clientNameMap.getOrDefault(inv.getClientId(), "Client #" + inv.getClientId().toString().substring(0, 8)) : "Unassigned";
            BigDecimal amt = inv.getAmount() != null ? inv.getAmount() : BigDecimal.ZERO;
            BigDecimal bal = inv.getBalance() != null ? inv.getBalance() : BigDecimal.ZERO;
            BigDecimal paid = inv.getPaidToDate() != null ? inv.getPaidToDate() : BigDecimal.ZERO;

            totalInvoiced = totalInvoiced.add(amt);
            totalPaid = totalPaid.add(paid);
            totalBalance = totalBalance.add(bal);

            invoiceDtos.add(CustomerInvoiceDto.builder()
                    .id(inv.getId())
                    .number(inv.getNumber())
                    .clientId(inv.getClientId())
                    .clientName(clientName)
                    .date(inv.getDate())
                    .dueDate(inv.getDueDate())
                    .amount(amt)
                    .balance(bal)
                    .paidToDate(paid)
                    .statusId(inv.getStatusId())
                    .build());
        }
        dto.setInvoices(invoiceDtos);
        dto.setTotalInvoiced(totalInvoiced);
        dto.setTotalPaid(totalPaid);
        dto.setOutstandingBalance(totalBalance);
        dto.setInvoicesCount(invoiceDtos.size());

        // 3. Payments
        List<PaymentEntity> paymentEntities = paymentRepository.findByCompanyId(c.getId());
        List<CustomerPaymentDto> paymentDtos = new ArrayList<>();
        for (PaymentEntity p : paymentEntities) {
            String clientName = p.getClientId() != null ? clientNameMap.getOrDefault(p.getClientId(), "Client") : "Client";
            paymentDtos.add(CustomerPaymentDto.builder()
                    .id(p.getId())
                    .number(p.getNumber())
                    .clientId(p.getClientId())
                    .clientName(clientName)
                    .amount(p.getAmount() != null ? p.getAmount() : BigDecimal.ZERO)
                    .date(p.getDate())
                    .build());
        }
        dto.setPayments(paymentDtos);

        // 4. Quotes
        List<QuoteEntity> quoteEntities = quoteRepository.findByCompanyId(c.getId());
        List<CustomerQuoteDto> quoteDtos = new ArrayList<>();
        for (QuoteEntity q : quoteEntities) {
            String clientName = q.getClientId() != null ? clientNameMap.getOrDefault(q.getClientId(), "Client") : "Client";
            quoteDtos.add(CustomerQuoteDto.builder()
                    .id(q.getId())
                    .number(q.getNumber())
                    .clientId(q.getClientId())
                    .clientName(clientName)
                    .amount(q.getAmount() != null ? q.getAmount() : BigDecimal.ZERO)
                    .statusId(q.getStatusId())
                    .date(q.getDate())
                    .dueDate(q.getDueDate())
                    .build());
        }
        dto.setQuotes(quoteDtos);

        // 5. Team Members / Employees
        List<CompanyUserEntity> userLinks = companyUserRepository.findByCompanyId(c.getId());
        List<CustomerTeamMemberDto> teamMembers = new ArrayList<>();
        for (CompanyUserEntity l : userLinks) {
            UserEntity u = userRepository.findById(l.getUserId()).orElse(null);
            if (u != null) {
                String role = l.isOwner() ? "Owner" : (l.isAdmin() ? "Admin" : "Employee");
                teamMembers.add(CustomerTeamMemberDto.builder()
                        .userId(u.getId())
                        .firstName(u.getFirstName())
                        .lastName(u.getLastName())
                        .email(u.getEmail())
                        .phone(u.getPhone())
                        .role(role)
                        .isOwner(l.isOwner())
                        .isAdmin(l.isAdmin())
                        .isLocked(l.isLocked())
                        .permissions(l.getPermissions())
                        .createdAt(u.getCreatedAt() != null ? u.getCreatedAt().getEpochSecond() : null)
                        .build());
            }
        }
        dto.setTeamMembers(teamMembers);
        dto.setUsersCount(teamMembers.size());

        // 6. Support Tickets
        List<SupportTicketEntity> ticketEntities = supportTicketRepository.findByCompanyIdOrderByCreatedAtDesc(c.getId());
        dto.setSupportTickets(ticketEntities.stream().map(this::toTicketDto).toList());

        return dto;
    }

    private SupportTicketDto toTicketDto(SupportTicketEntity t) {
        String companyName = "Unknown";
        if (t.getCompanyId() != null) {
            companyName = companyRepository.findById(t.getCompanyId())
                    .map(CompanyEntity::getCompanyName)
                    .orElse("Unknown");
        }

        String reporterEmail = userRepository.findById(t.getReporterUserId())
                .map(UserEntity::getEmail)
                .orElse("Unknown");

        return SupportTicketDto.builder()
                .id(t.getId())
                .ticketNumber(t.getTicketNumber())
                .accountId(t.getAccountId())
                .companyId(t.getCompanyId())
                .companyName(companyName)
                .reporterEmail(reporterEmail)
                .subject(t.getSubject())
                .status(t.getStatus())
                .priority(t.getPriority())
                .category(t.getCategory())
                .createdAt(t.getCreatedAt() != null ? t.getCreatedAt().getEpochSecond() : null)
                .updatedAt(t.getUpdatedAt() != null ? t.getUpdatedAt().getEpochSecond() : null)
                .resolvedAt(t.getResolvedAt() != null ? t.getResolvedAt().getEpochSecond() : null)
                .build();
    }

    @Override
    @Transactional
    public Map<String, Object> adminLogin(String email, String password) {
        if (email == null || password == null) {
            throw new IllegalArgumentException("Email and password are required");
        }

        UserEntity user = userRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new IllegalArgumentException("Invalid administrative credentials"));

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new IllegalArgumentException("Invalid administrative credentials");
        }

        List<CompanyUserEntity> userLinks = companyUserRepository.findByUserId(user.getId());
        boolean hasAdminLink = userLinks.stream().anyMatch(l -> l.isOwner() || l.isAdmin());
        boolean isOperator = "admin@invoicely.com".equalsIgnoreCase(user.getEmail()) || hasAdminLink;

        if (!isOperator) {
            throw new IllegalArgumentException("Access denied: Not an authorized platform administrator");
        }

        UUID companyId = userLinks.isEmpty() ? UUID.randomUUID() : userLinks.get(0).getCompanyId();
        UUID accountId = user.getOrganizationId() != null ? user.getOrganizationId() : (userLinks.isEmpty() ? UUID.randomUUID() : userLinks.get(0).getAccountId());
        String token = jwtTokenProvider.generateToken(user.getId(), user.getEmail(), companyId, accountId);

        platformAuditLogRepository.save(PlatformAuditLogEntity.builder()
                .adminId(user.getId())
                .action("ADMIN_LOGIN")
                .targetAccountId(accountId)
                .targetCompanyId(companyId)
                .details("Platform super-admin logged into Operator HQ")
                .build());

        Map<String, Object> adminInfo = new HashMap<>();
        adminInfo.put("id", user.getId().toString());
        adminInfo.put("email", user.getEmail());
        adminInfo.put("name", (user.getFirstName() != null ? user.getFirstName() + " " + (user.getLastName() != null ? user.getLastName() : "") : user.getEmail()).trim());
        adminInfo.put("role", "SUPER_ADMIN");

        return Map.of(
                "token", token,
                "admin", adminInfo
        );
    }
}
