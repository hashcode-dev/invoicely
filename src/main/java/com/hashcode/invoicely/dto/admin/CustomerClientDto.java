package com.hashcode.invoicely.dto.admin;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CustomerClientDto {

    private UUID id;
    private String name;

    @JsonProperty("client_number")
    private String clientNumber;

    private String phone;
    private String website;

    private BigDecimal balance;

    @JsonProperty("paid_to_date")
    private BigDecimal paidToDate;
}
