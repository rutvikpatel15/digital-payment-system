package com.rutvik.payment.wallet;

import com.rutvik.payment.wallet.controller.WalletController;
import com.rutvik.payment.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(WalletController.class)
@AutoConfigureMockMvc(addFilters=false)
class WalletControllerTest {
  @Autowired MockMvc mvc;
  @MockitoBean WalletService service;
  @Test void rejectsZeroTransferAmount() throws Exception {
    mvc.perform(post("/api/v1/wallets/transfers")
      .header("Idempotency-Key","test")
      .contentType("application/json")
      .content("{\"sourceWallet\":\"00000000-0000-4000-8000-000000000001\",\"destinationWallet\":\"00000000-0000-4000-8000-000000000002\",\"amount\":0}"))
      .andExpect(status().isBadRequest());
  }
}
