<#-- Keycloak's own page has two links that are both called "Click here" -->
<#import "template.ftl" as layout>
<@layout.registrationLayout; section>
    <#if section = "header">
        ${msg("pageExpiredTitle")}
    <#elseif section = "form">
        <p>${msg("sentinelExpired")}</p>
        <p class="buttons">
            <a id="loginRestartLink" class="button primary" href="${url.loginRestartFlowUrl}">${msg("sentinelStartAgain")}</a>
            <a id="loginContinueLink" class="button plain" href="${url.loginAction}">${msg("sentinelContinue")}</a>
        </p>
    </#if>
</@layout.registrationLayout>
