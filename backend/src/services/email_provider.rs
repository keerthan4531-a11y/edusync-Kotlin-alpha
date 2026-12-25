use std::sync::OnceLock;

use lettre::{
    message::{header::ContentType, Mailbox, MultiPart, SinglePart},
    transport::smtp::authentication::Credentials,
    AsyncSmtpTransport, AsyncTransport, Message, Tokio1Executor,
};

use crate::config::env::AppConfig;

#[derive(Clone)]
pub struct EmailRuntime {
    pub smtp_host: String,
    pub smtp_port: u16,
    pub smtp_user: Option<String>,
    pub smtp_password: Option<String>,
    pub from_email: String,
    pub from_name: String,
    pub smtp_starttls: bool,
    pub smtp_ssl_tls: bool,
    pub resend_api_key: Option<String>,
    pub resend_from_email: String,
    pub app_deep_link_base: String,
    pub http_client: reqwest::Client,
}

static EMAIL_RUNTIME: OnceLock<EmailRuntime> = OnceLock::new();

pub fn init_email_runtime(config: &AppConfig, http_client: reqwest::Client) {
    let runtime = EmailRuntime {
        smtp_host: config.smtp_host.clone(),
        smtp_port: config.smtp_port,
        smtp_user: config.smtp_user.clone(),
        smtp_password: config.smtp_password.clone(),
        from_email: config.from_email.clone(),
        from_name: config.from_name.clone(),
        smtp_starttls: config.smtp_starttls,
        smtp_ssl_tls: config.smtp_ssl_tls,
        resend_api_key: config.resend_api_key.clone(),
        resend_from_email: config.resend_from_email.clone(),
        app_deep_link_base: config.app_deep_link_base.clone(),
        http_client,
    };
    let _ = EMAIL_RUNTIME.set(runtime);
}

pub fn email_runtime() -> Option<&'static EmailRuntime> {
    EMAIL_RUNTIME.get()
}

/// Strict single-recipient email payload (never put multiple students in To or CC).
#[derive(Debug, Clone)]
pub struct IndividualEmailPayload {
    pub to_email: String,
    pub to_name: String,
    pub subject: String,
    pub title: String,
    pub body: String,
    pub cta_label: String,
    pub cta_url: String,
    pub category_badge: String,
}

fn html_escape(input: &str) -> String {
    input
        .replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
        .replace('\'', "&#39;")
}

pub fn render_notification_email(payload: &IndividualEmailPayload) -> (String, String) {
    let greeting_name = payload
        .to_name
        .split_whitespace()
        .next()
        .filter(|s| !s.is_empty())
        .unwrap_or("Student");

    let safe_name = html_escape(greeting_name);
    let safe_title = html_escape(&payload.title);
    let safe_body = html_escape(&payload.body).replace('\n', "<br/>");
    let safe_badge = html_escape(&payload.category_badge);
    let safe_cta_label = html_escape(&payload.cta_label);
    let safe_cta_url = html_escape(&payload.cta_url);

    let plain = format!(
        "Hi {greeting_name},\n\n{title}\n\n{body}\n\n{cta_label}: {cta_url}\n\n— EduSync Notifications",
        title = payload.title,
        body = payload.body,
        cta_label = payload.cta_label,
        cta_url = payload.cta_url,
    );

    let html = format!(
        r#"<!DOCTYPE html>
<html lang="en">
<head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/></head>
<body style="margin:0;padding:0;background:#090D16;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;color:#F8FAFC;">
  <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background:#090D16;padding:32px 16px;">
    <tr>
      <td align="center">
        <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:540px;background:#111827;border:1px solid #1E293B;border-radius:16px;overflow:hidden;">
          <tr>
            <td style="padding:24px 28px 16px;border-bottom:1px solid #1E293B;">
              <span style="font-size:18px;font-weight:700;color:#FFFFFF;letter-spacing:-0.02em;">EduSync</span>
              <span style="display:inline-block;margin-left:10px;padding:3px 9px;background:rgba(56,189,248,0.14);color:#38BDF8;border:1px solid rgba(56,189,248,0.32);border-radius:999px;font-size:10px;font-weight:700;letter-spacing:0.06em;">{safe_badge}</span>
            </td>
          </tr>
          <tr>
            <td style="padding:24px 28px 28px;">
              <p style="margin:0 0 12px;font-size:14px;color:#94A3B8;">Hi {safe_name},</p>
              <h1 style="margin:0 0 12px;font-size:20px;line-height:1.3;font-weight:700;color:#FFFFFF;">{safe_title}</h1>
              <p style="margin:0 0 24px;font-size:14px;line-height:1.6;color:#CBD5E1;">{safe_body}</p>
              <a href="{safe_cta_url}" style="display:inline-block;padding:12px 22px;background:#38BDF8;color:#090D16;text-decoration:none;font-size:13px;font-weight:700;border-radius:999px;">{safe_cta_label}</a>
            </td>
          </tr>
          <tr>
            <td style="padding:16px 28px;background:#0B1220;border-top:1px solid #1E293B;">
              <p style="margin:0;font-size:11px;line-height:1.5;color:#64748B;">Sent individually to your EduSync account for high-priority alerts. Routine XP, grade, and activity updates remain in-app only.</p>
            </td>
          </tr>
        </table>
      </td>
    </tr>
  </table>
</body>
</html>"#
    );

    (plain, html)
}

/// Provider abstraction: uses Gmail/SMTP STARTTLS when `SMTP_USER` + `SMTP_PASSWORD` are set,
/// falls back to Resend HTTPS API when `RESEND_API_KEY` is configured, and fails gracefully
/// without ever panicking or affecting the in-app notification record.
pub async fn send_individual_email(
    runtime: &EmailRuntime,
    payload: &IndividualEmailPayload,
) -> Result<(), String> {
    let to_addr = payload.to_email.trim();
    if to_addr.is_empty() || !to_addr.contains('@') {
        return Err("Recipient email address is missing or invalid".to_string());
    }

    let (plain_body, html_body) = render_notification_email(payload);

    if let (Some(smtp_user), Some(smtp_pass)) = (
        runtime.smtp_user.as_deref(),
        runtime.smtp_password.as_deref(),
    ) {
        return send_via_smtp(
            runtime,
            smtp_user,
            smtp_pass,
            payload,
            &plain_body,
            &html_body,
        )
        .await;
    }

    if let Some(resend_key) = runtime.resend_api_key.as_deref() {
        return send_via_resend(runtime, resend_key, payload, &plain_body, &html_body).await;
    }

    Err("No email provider configured (set SMTP_USER/SMTP_PASSWORD or RESEND_API_KEY)".to_string())
}

async fn send_via_smtp(
    runtime: &EmailRuntime,
    smtp_user: &str,
    smtp_pass: &str,
    payload: &IndividualEmailPayload,
    plain_body: &str,
    html_body: &str,
) -> Result<(), String> {
    let from_parsed = runtime
        .from_email
        .parse()
        .map_err(|e| format!("Invalid FROM_EMAIL: {e}"))?;
    let to_parsed = payload
        .to_email
        .trim()
        .parse()
        .map_err(|e| format!("Invalid recipient email: {e}"))?;

    let from_box = Mailbox::new(Some(runtime.from_name.clone()), from_parsed);
    let to_box = Mailbox::new(Some(payload.to_name.clone()), to_parsed);

    let message = Message::builder()
        .from(from_box)
        .to(to_box)
        .subject(payload.subject.clone())
        .multipart(
            MultiPart::alternative()
                .singlepart(
                    SinglePart::builder()
                        .header(ContentType::TEXT_PLAIN)
                        .body(plain_body.to_string()),
                )
                .singlepart(
                    SinglePart::builder()
                        .header(ContentType::TEXT_HTML)
                        .body(html_body.to_string()),
                ),
        )
        .map_err(|e| format!("Failed to build email message: {e}"))?;

    let creds = Credentials::new(smtp_user.to_string(), smtp_pass.to_string());
    let mailer: AsyncSmtpTransport<Tokio1Executor> = if runtime.smtp_ssl_tls {
        AsyncSmtpTransport::<Tokio1Executor>::relay(&runtime.smtp_host)
            .map_err(|e| format!("SMTP relay init failed: {e}"))?
            .port(runtime.smtp_port)
            .credentials(creds)
            .build()
    } else if runtime.smtp_starttls {
        AsyncSmtpTransport::<Tokio1Executor>::starttls_relay(&runtime.smtp_host)
            .map_err(|e| format!("SMTP STARTTLS init failed: {e}"))?
            .port(runtime.smtp_port)
            .credentials(creds)
            .build()
    } else {
        AsyncSmtpTransport::<Tokio1Executor>::builder_dangerous(&runtime.smtp_host)
            .port(runtime.smtp_port)
            .credentials(creds)
            .build()
    };

    mailer
        .send(message)
        .await
        .map(|_| ())
        .map_err(|e| format!("SMTP send failed: {e}"))
}

async fn send_via_resend(
    runtime: &EmailRuntime,
    api_key: &str,
    payload: &IndividualEmailPayload,
    plain_body: &str,
    html_body: &str,
) -> Result<(), String> {
    let from_header = format!("{} <{}>", runtime.from_name, runtime.resend_from_email);
    let body = serde_json::json!({
        "from": from_header,
        "to": [payload.to_email.trim()],
        "subject": payload.subject,
        "html": html_body,
        "text": plain_body,
    });
    let res = runtime
        .http_client
        .post("https://api.resend.com/emails")
        .bearer_auth(api_key)
        .json(&body)
        .send()
        .await
        .map_err(|e| format!("Resend request failed: {e}"))?;

    if res.status().is_success() {
        Ok(())
    } else {
        let status = res.status();
        let err_txt = res.text().await.unwrap_or_default();
        Err(format!("Resend HTTP {status}: {err_txt}"))
    }
}
