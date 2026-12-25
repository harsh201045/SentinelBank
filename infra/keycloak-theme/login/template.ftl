<#-- The frame around every sign-in page. Based on base/login/template.ftl of Keycloak 26.8: compare it after a big update. -->
<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false>
<!DOCTYPE html>
<html lang="${lang}"<#if realm.internationalizationEnabled> dir="${(locale.rtl)?then('rtl','ltr')}"</#if>>
<head>
    <meta charset="utf-8">
    <#list properties.meta?split(' ') as meta>
    <meta name="${meta?split('==')[0]}" content="${meta?split('==')[1]}">
    </#list>
    <title>${title!}</title>
    <link rel="icon" type="image/svg+xml" href="${url.resourcesPath}/img/icon.svg">
    <link rel="preload" href="${url.resourcesPath}/fonts/anek-latin-latin-wght-normal.woff2" as="font" type="font/woff2" crossorigin>
    <#list properties.styles?split(' ') as style>
    <link href="${url.resourcesPath}/${style}" rel="stylesheet">
    </#list>
    <script type="importmap">
        { "imports": { "rfc4648": "${url.resourcesCommonPath}/vendor/rfc4648/rfc4648.js" } }
    </script>
    <#list properties.scripts?split(' ') as script>
    <script src="${url.resourcesPath}/${script}" type="module"></script>
    </#list>
    <script src="${url.resourcesPath}/js/menu-button-links.js" type="module"></script>
    <#if scripts??>
        <#list scripts as script>
    <script src="${script}" type="text/javascript"></script>
        </#list>
    </#if>
    <#-- Continues by itself when somebody signs in in another tab -->
    <script type="module">
        <#outputformat "JavaScript">
        import { startSessionPolling } from ${(url.resourcesPath + "/js/authChecker.js")?c};
        startSessionPolling(${url.ssoLoginInOtherTabsUrl?c});
        </#outputformat>
    </script>
    <#if authenticationSession??>
    <script type="module">
        <#outputformat "JavaScript">
        import { checkAuthSession } from ${(url.resourcesPath + "/js/authChecker.js")?c};
        checkAuthSession(${authenticationSession.authSessionIdHash?c});
        </#outputformat>
    </script>
    </#if>
</head>

<body data-page-id="login-${pageId}">
<div class="frame">
    <header class="brand-side">
        <p class="brand"><img src="${url.resourcesPath}/img/icon.svg" alt="" width="36" height="36">${realm.displayName!'SentinelBank'}</p>
        <div class="pitch">
            <p class="headline">${msg("sentinelHeadline")}</p>
            <p>${msg("sentinelIntro")}</p>
        </div>
        <img class="rosette" src="${url.resourcesPath}/img/rosette.svg" alt="">
    </header>

    <main>
        <div class="form-side">
            <#if realm.internationalizationEnabled && locale.supported?size gt 1>
            <div class="menu-button-links languages" id="kc-locale">
                <button id="kc-current-locale-link" class="button plain" aria-label="${msg("languages")}" aria-haspopup="true" aria-expanded="false" aria-controls="language-switch1">${locale.current}</button>
                <ul role="menu" tabindex="-1" aria-labelledby="kc-current-locale-link" aria-activedescendant="" id="language-switch1">
                    <#list locale.supported as l>
                    <li role="none"><a role="menuitem" id="language-${l?counter}" href="${l.url}">${l.label}</a></li>
                    </#list>
                </ul>
            </div>
            </#if>

            <#if auth?has_content && auth.showUsername() && !auth.showResetCredentials()>
                <#nested "show-username">
                <p id="kc-username">
                    <strong id="kc-attempted-username">${auth.attemptedUsername}</strong>
                    <a id="reset-login" href="${url.loginRestartFlowUrl}">${msg("restartLoginTooltip")}</a>
                </p>
            <#else>
                <h1 id="kc-page-title"><#nested "header"></h1>
                <#if pageId == "login"><p class="hint">${msg("sentinelSignInHint")}</p></#if>
            </#if>

            <#-- App-initiated actions should not see warning messages about the need to complete the action during login -->
            <#if displayMessage && message?has_content && (message.type != 'warning' || !isAppInitiatedAction??)>
            <p class="message ${message.type}" role="${(message.type == 'error')?then('alert', 'status')}">${kcSanitize(message.summary)?no_esc}</p>
            </#if>

            <#nested "form">
            <#if pageId == "error"><p class="buttons"><a class="button primary" href="${properties.portalUrl}">${msg("sentinelToSignIn")}</a></p></#if>

            <#if auth?has_content && auth.showTryAnotherWayLink()>
            <form id="kc-select-try-another-way-form" action="${url.loginAction}" method="post">
                <button class="link" id="try-another-way" name="tryAnotherWay" value="on">${msg("doTryAnotherWay")}</button>
            </form>
            </#if>
            <#if switchOrganizationEnabled?? && switchOrganizationEnabled>
            <form id="kc-switch-organization-form" action="${url.loginAction}" method="post">
                <button class="link" id="switch-organization" name="switchOrganization" value="true">${msg("doSwitchOrganization")}</button>
            </form>
            </#if>

            <#nested "socialProviders">
            <#if displayInfo><div id="kc-info"><#nested "info"></div></#if>
            <#if pageId == "login" && !realm.resetPasswordAllowed><p class="hint forgotten">${msg("sentinelForgotten")}</p></#if>
        </div>
        <p class="legal">${msg("sentinelNotice")}</p>
    </main>
</div>
</body>
</html>
</#macro>
