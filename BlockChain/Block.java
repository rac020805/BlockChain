package BlockChain;

import java.io.Serializable;
import java.io.UnsupportedEncodingException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Date;

public class Block implements Serializable{
	private static final long serialVersionUID = 1L;
	private String data; // information secured in the chain
	private long timestamp; // timestamp of when the block was created
	private int nonce; // int that we can change the value of during mining
	private String hash; // hash of the block
	private String prevHash; // the previous block's hash
	
	// default constructor (Genesis block)
	public Block() {
		data = "Genesis Block";
		prevHash = "0";
		timestamp = new Date().getTime();
		nonce = 0;
		hash = calculateBlockHash();
	}
	
	// constructor for a new block if data is passed
	public Block(String data) {
		this.data = data;
		prevHash = "";
		timestamp = new Date().getTime();
		nonce = 0;
		hash = calculateBlockHash();
	}
	
	public String calculateBlockHash() {
		// combine all the instance variables into one large String
		String instanceVarData = data + timestamp + nonce + prevHash;
		
		MessageDigest myDigest = null;
		byte[] hashBytes = null;
		
		// make a new message digest object that implements the hash function
		try {
			myDigest = MessageDigest.getInstance("SHA-256");
			// run combined String through the digest hashing algorithm to get an array of bytes representing the hash
			hashBytes = myDigest.digest(instanceVarData.getBytes("UTF-8"));
		} catch (NoSuchAlgorithmException | UnsupportedEncodingException e) {e.printStackTrace();}
		
		// convert hash to String
		StringBuffer buffer = new StringBuffer();
		for (byte b: hashBytes) {
		      buffer.append(String.format("%02x", b));
		}
		String hashStr = buffer.toString();
		
		return hashStr;
	}
	
	// GETTERS AND SETTERS
	public void setHash() {
		hash = calculateBlockHash();
	}
	
	public String getHash() {
		return hash;
	}
	
	public void setPrevHash(String prevHash) {
		this.prevHash = prevHash;
	}
	
	public String getPrevHash() {
		return prevHash;
	}
	
	public void setNonce(int nonce) {
		this.nonce = nonce;
	}
	
	public int getNonce() {
		return nonce;
	}
	
	// toString method
	@Override
	public String toString() {
		return "Block{\n\tData: " + data + "\n\tTimestamp: " + timestamp + "\n\tNonce: " + nonce + "\n\tHash: " + hash + "\n\tPrevious Hash: " + prevHash + "\n}";
	}
}