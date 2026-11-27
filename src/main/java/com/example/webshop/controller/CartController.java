package com.example.webshop.controller;

import com.example.webshop.config.Messages;
import com.example.webshop.exception.BusinessException;
import com.example.webshop.security.ShopUserDetails;
import com.example.webshop.service.CartService;
import com.example.webshop.util.Ids;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Shopping cart. All operations work on the cart of the authenticated user only;
 * the client never sends prices or a cart id. Cart items are addressed by product id.
 */
@Controller
@RequestMapping("/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;
    private final Messages messages;

    @GetMapping
    public String view(@AuthenticationPrincipal ShopUserDetails principal, Model model) {
        model.addAttribute("cart", cartService.getCart(principal.getId()));
        return "cart/view";
    }

    @PostMapping("/add")
    public String add(@AuthenticationPrincipal ShopUserDetails principal,
                      @RequestParam("productId") String productId,
                      @RequestParam(name = "quantity", defaultValue = "1") int quantity,
                      RedirectAttributes redirectAttributes) {
        try {
            cartService.addProduct(principal.getId(), productId, quantity);
            redirectAttributes.addFlashAttribute("successMessage", messages.get("cart.added"));
            redirectAttributes.addFlashAttribute("showCartLink", true);
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", messages.get(ex));
        }
        // productId is user input: it is used in the redirect only when it is a valid ObjectId.
        return Ids.parse(productId) != null ? "redirect:/products/" + productId : "redirect:/products";
    }

    @PostMapping("/items/{productId}/update")
    public String update(@AuthenticationPrincipal ShopUserDetails principal,
                         @PathVariable("productId") String productId,
                         @RequestParam("quantity") int quantity,
                         RedirectAttributes redirectAttributes) {
        try {
            cartService.updateQuantity(principal.getId(), productId, quantity);
            redirectAttributes.addFlashAttribute("successMessage", messages.get("cart.updated"));
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", messages.get(ex));
        }
        return "redirect:/cart";
    }

    @PostMapping("/items/{productId}/remove")
    public String remove(@AuthenticationPrincipal ShopUserDetails principal,
                         @PathVariable("productId") String productId,
                         RedirectAttributes redirectAttributes) {
        cartService.removeItem(principal.getId(), productId);
        redirectAttributes.addFlashAttribute("successMessage", messages.get("cart.removed"));
        return "redirect:/cart";
    }
}
