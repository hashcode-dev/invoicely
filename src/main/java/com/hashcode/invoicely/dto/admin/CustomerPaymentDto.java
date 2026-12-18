package com.hashcode.invoicely.dto.admin;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CustomerPaymentDto {

    private UUID id;
    private String number;

    @JsonProperty("client_id")
    private UUID clientId;

    @JsonProperty("client_name")
    private String clientName;

    private BigDecimal amount;
    private LocalDate date;
}
