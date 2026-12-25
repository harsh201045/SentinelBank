<#-- Keycloak's own page shows the same sentence twice if a message has no title -->
<#import "template.ftl" as layout>
<@layout.registrationLayout displayMessage=false; section>
    <#if section = "header">
        <#if messageHeader??>${kcSanitize(msg("${messageHeader}"))?no_esc}<#else>${message.summary}</#if>
    <#elseif section = "form">
        <div id="kc-info-message">
            <#if messageHeader?? || requiredActions??>
            <p>${message.summary}<#if requiredActions??><#list requiredActions>: <b><#items as action>${kcSanitize(msg("requiredAction.${action}"))?no_esc}<#sep>, </#items></b></#list></#if></p>
            </#if>
            <#-- Keycloak has no link if it doesn't know the application. There is only one here. -->
            <#if !skipLink?? && pageRedirectUri?has_content>
            <p><a class="button primary" href="${pageRedirectUri}">${msg("backToApplication")}</a></p>
            <#elseif !skipLink?? && actionUri?has_content>
            <p><a class="button primary" href="${actionUri}">${msg("sentinelGoOn")}</a></p>
            <#else>
            <p><a class="button primary" href="${properties.portalUrl}">${msg("sentinelToSignIn")}</a></p>
            </#if>
        </div>
    </#if>
</@layout.registrationLayout>
