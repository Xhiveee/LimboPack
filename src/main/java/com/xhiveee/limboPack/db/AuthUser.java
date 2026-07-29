package com.xhiveee.limboPack.db;

public class AuthUser {

  private final String nickname;
  private final String lowercaseNickname;
  private final String uuid;
  private final String passwordHash;
  private final String regIp;
  private final String loginIp;
  private final String sessionIp;
  private final long sessionIssuedAt;
  private final long regDate;
  private final long loginDate;

  public AuthUser(String nickname, String lowercaseNickname, String uuid, String passwordHash,
      String regIp, String loginIp, String sessionIp, long sessionIssuedAt,
      long regDate, long loginDate) {
    this.nickname = nickname;
    this.lowercaseNickname = lowercaseNickname;
    this.uuid = uuid;
    this.passwordHash = passwordHash;
    this.regIp = regIp;
    this.loginIp = loginIp;
    this.sessionIp = sessionIp;
    this.sessionIssuedAt = sessionIssuedAt;
    this.regDate = regDate;
    this.loginDate = loginDate;
  }

  public String getNickname() {
    return this.nickname;
  }

  public String getLowercaseNickname() {
    return this.lowercaseNickname;
  }

  public String getUuid() {
    return this.uuid;
  }

  public String getPasswordHash() {
    return this.passwordHash;
  }

  public String getRegIp() {
    return this.regIp;
  }

  public String getLoginIp() {
    return this.loginIp;
  }

  public String getSessionIp() {
    return this.sessionIp;
  }

  public long getSessionIssuedAt() {
    return this.sessionIssuedAt;
  }

  public long getRegDate() {
    return this.regDate;
  }

  public long getLoginDate() {
    return this.loginDate;
  }

  public boolean isRegistered() {
    return this.passwordHash != null && !this.passwordHash.isBlank();
  }
}
