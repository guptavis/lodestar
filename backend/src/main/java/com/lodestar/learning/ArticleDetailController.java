package com.lodestar.learning;

import com.lodestar.article.ArticleDetail;
import com.lodestar.article.ArticleRepository;
import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import com.lodestar.common.ApiException;
import com.lodestar.popular.HackerNewsService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ArticleDetailController {

    private final UserService users;
    private final ArticleRepository articles;

    public ArticleDetailController(UserService users, ArticleRepository articles) {
        this.users = users;
        this.articles = articles;
    }

    @GetMapping("/api/items/{articleId}")
    public ArticleDetail detail(@PathVariable long articleId, Authentication authentication) {
        User user = users.currentUser(authentication);
        if (articles.findById(articleId).isEmpty()
                || !articles.isSubscribedOrPublicFeed(
                        user.id(), articleId, HackerNewsService.HN_RSS_URL)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Article not found");
        }
        return articles.findDetailById(articleId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Article not found"));
    }
}
