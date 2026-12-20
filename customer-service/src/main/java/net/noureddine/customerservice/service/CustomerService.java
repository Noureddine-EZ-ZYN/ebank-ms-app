package net.noureddine.customerservice.service;

import net.noureddine.customerservice.dto.TelegramLinkResponse;
import net.noureddine.customerservice.entities.Customer;
import net.noureddine.customerservice.repository.CustomerRepository;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class CustomerService {
    private final CustomerRepository customerRepository;
    private final TelegramLinkService telegramLinkService;

    public CustomerService(CustomerRepository customerRepository,
                           TelegramLinkService telegramLinkService) {
        this.customerRepository = customerRepository;
        this.telegramLinkService = telegramLinkService;
    }

    @McpTool(description = "Get All customers")
    public List<Customer> getAllCustomers(){
        return customerRepository.findAll();
    }

    @McpTool(description = "Find a customer by id")
    public Customer findCustomerById(@McpToolParam(description = "the customer id") Long id){
        return customerRepository.findById(id)
                .orElseThrow(()->new RuntimeException("Customer Not found"));
    }

    @McpTool(description = "Find the E-Bank customer linked to a Telegram chat ID")
    public TelegramLinkResponse findCustomerByTelegramChatId(
            @McpToolParam(description = "the Telegram chat id") Long telegramChatId) {
        return telegramLinkService.findLinkedCustomerByChatId(telegramChatId);
    }

    @McpTool(description = "save a new customer")
    public Customer saveCustomer(@McpToolParam(description = "the customer to save(name,email)") Customer customer){
        return customerRepository.save(customer);
    }
}
